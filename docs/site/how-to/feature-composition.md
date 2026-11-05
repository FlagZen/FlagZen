# How to Use a Feature Inside a Variant

Let one feature's variant depend on a second, independently flagged feature.

## Goal

A variant of one feature calls the proxy of another feature, so that two flags combine.
For example, the `EXPRESS` checkout takes its payment through whichever payment gateway
the `payment-gateway` flag selects:

| `checkout` | `payment-gateway` | Result                        |
| ---------- | ----------------- | ----------------------------- |
| `CLASSIC`  | any               | `classic: invoice for 100`    |
| `EXPRESS`  | `CARD`            | `express: card charged 100`   |
| `EXPRESS`  | `WALLET`          | `express: wallet charged 100` |

Each flag switches independently, and each call reads both flags again.

## Prerequisites

- FlagZen basics: `@Feature`, `@Variant`, `FeatureDispatcher`
- For the Spring steps: [Spring Boot integration](spring-boot.md)

## How variants are created

FlagZen creates a **new variant instance on every proxy method call**, with the variant's
no-arg constructor. Two consequences follow:

- A variant cannot receive collaborators through its constructor, so it cannot receive
  another feature's proxy that way.
- In Spring, a variant is **not a Spring bean**. `@Autowired`, `@Value` and constructor
  injection have no effect on it, even when the class also carries `@Component`.

So the variant needs one access point to the application's dispatcher. The steps below
set up that access point once and use it from any variant.

## Steps

### 1. Define both features

```java
@Feature("checkout")
public interface Checkout {
    enum Variant { CLASSIC, EXPRESS }

    String pay(int cents);
}

@Feature("payment-gateway")
public interface PaymentGateway {
    enum Variant { CARD, WALLET }

    String charge(int cents);
}
```

Give `PaymentGateway` its variants (`CardGateway`, `WalletGateway`) as usual.

### 2. Add an access point to the dispatcher

Create one small class that holds the application's `FeatureDispatcher`:

```java
public final class Features {

    private static volatile FeatureDispatcher dispatcher;

    private Features() {
    }

    public static void use(FeatureDispatcher featureDispatcher) {
        dispatcher = Objects.requireNonNull(featureDispatcher, "featureDispatcher");
    }

    public static <T> T resolve(Class<T> featureType) {
        FeatureDispatcher current = dispatcher;
        if (current == null) {
            throw new IllegalStateException("Features.use(dispatcher) was not called before the first dispatch");
        }
        return current.resolve(featureType);
    }
}
```

Use the **same** dispatcher that serves the rest of the application. The inner feature
then uses the same flag provider, hooks and context accessors as the outer feature.

### 3. Use the inner feature in the variant

```java
@Variant(value = "EXPRESS", of = Checkout.class)
public class ExpressCheckout implements Checkout {

    private final PaymentGateway gateway = Features.resolve(PaymentGateway.class);

    @Override
    public String pay(int cents) {
        return "express: " + gateway.charge(cents);
    }
}
```

`resolve` returns the cached proxy, so the field costs one cache lookup per variant instance.
The proxy reads the `payment-gateway` flag on each `charge` call.

### 4a. Install the dispatcher (plain Java)

Install the dispatcher at startup, before the first dispatch:

```java
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider));
Features.use(dispatcher);

Checkout checkout = dispatcher.resolve(Checkout.class);
checkout.pay(100);
```

### 4b. Install the dispatcher (Spring Boot)

The auto-configuration creates the `FeatureDispatcher` bean. Hand it to the access point
with a `SmartInitializingSingleton`, which runs once all singletons exist:

```java
@Configuration
class FlagZenConfig {

    @Bean
    SmartInitializingSingleton installFeatures(FeatureDispatcher featureDispatcher) {
        return () -> Features.use(featureDispatcher);
    }
}
```

Inject the outer feature as usual. The variant reaches the inner feature through
`Features`:

```java
@Service
class OrderService {
    private final Checkout checkout;

    OrderService(Checkout checkout) {
        this.checkout = checkout;
    }
}
```

The auto-configuration registers every feature as a bean, the inner one included. A
Spring component can still inject `PaymentGateway` directly. Only variants need the
access point.

### 5. Test the combination

In a test, install a dispatcher over a test flag provider, then set both flags:

```java
private final Map<String, String> flags = new ConcurrentHashMap<>();

@BeforeEach
void installDispatcher() {
    FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
    Features.use(FlagZen.dispatcher(c -> c.provider(provider)));
}

@Test
void expressCheckoutUsesTheSelectedGateway() {
    Checkout checkout = Features.resolve(Checkout.class);
    flags.put("checkout", "EXPRESS");
    flags.put("payment-gateway", "WALLET");

    assertThat(checkout.pay(100)).isEqualTo("express: wallet charged 100");
}
```

`@PinFlag` and `TestFlagContext` use their own dispatcher, which `Features` does not see.
Pins therefore reach the outer feature only when you resolve it from the test context,
and never reach the inner one. Use the provider above for combinations.

## Behavior to know

- **Evaluation context.** The inner proxy reads the same `FlagContext` as the outer one,
  because both run on the same thread. A call inside
  `FlagContext.run(context, ...)` targets both flags with that context. A context bound
  with `resolve(Checkout.class, context)` does not: it covers the outer flag only.
- **Hooks.** Each proxy call emits its own `DispatchEvent`. The outer event comes first,
  then the inner one when the variant calls the inner proxy.
- **No self-reference.** Do not call the outer feature inside its own variant. When the
  flag selects that variant again, the call recurses until `StackOverflowError`.
- **State.** A new variant instance serves each call, so keep variants stateless. Store
  shared state in the class the variant reaches through `Features`, or in the inner
  feature.

## Result

One feature's variant combines with another feature's flag. Each flag switches on its
own, in plain Java and in Spring Boot.

## See Also

- [Integrate with Spring Boot](spring-boot.md)
- [Use Evaluation Context for Targeting](evaluation-context.md)
- [Observe Flag Usage with Hooks](hooks.md)
- [Example code](https://github.com/FlagZen/FlagZen/tree/main/flagzen-examples/src/main/java/com/flagzen/examples/composition)
