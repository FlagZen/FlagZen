# Spring Boot Auto-Configuration Reference

Spring Boot auto-configuration for FlagZen feature flag injection.

**Module**: `flagzen-spring`

## Overview

The Spring Boot starter automatically:

1. Creates a `FeatureDispatcher` bean from the available `FlagProvider`
2. Discovers all `@Feature` interfaces via `ServiceLoader<FeatureMetadata>`
3. Registers a Spring bean for each feature interface
4. Enables `@Autowired` injection of feature proxies into Spring beans

## Installation

```gradle
dependencies {
    implementation("com.flagzen:flagzen-spring:2.0.0")
}
```

Requires Spring Boot 2.7+ and Java 17+.

## Auto-Configuration Class

```java
@AutoConfiguration
@ConditionalOnClass(FeatureDispatcher.class)
@Import(FeatureProxyRegistrar.class)
public class FlagZenAutoConfiguration {
    @Bean
    @ConditionalOnMissingBean
    public FeatureDispatcher featureDispatcher(
            ObjectProvider<FlagProvider> flagProvider,
            ObjectProvider<DispatchHook> dispatchHooks,
            ObjectProvider<HookFailureHandler> hookFailureHandler,
            ObjectProvider<FeatureCatalog> featureCatalog,
            ObjectProvider<ContextAccessor> contextAccessors,
            ObjectProvider<EvaluationContext> defaultContext) {
        FlagProvider provider = flagProvider.getIfAvailable(() -> {
            log.warn("No FlagProvider bean found; activating InMemoryFlagProvider fallback (dev/test only)");
            return new InMemoryFlagProvider();
        });
        // dispatchHooks.orderedStream(), an optional hookFailureHandler, every
        // ContextAccessor bean and an optional EvaluationContext bean are passed to the
        // DefaultFeatureDispatcher (see "Dispatch Hooks" and "Evaluation Context"),
        // together with the feature catalog FeatureProxyRegistrar already built
        ...
    }
}
```

The snippet is abridged. The `DispatchHook` and `HookFailureHandler` parameters exist since v2.0.0.

The feature catalog (the discovered features and their variants) is built once per application context, by `FeatureProxyRegistrar`. The dispatcher reuses it, so startup completeness warnings appear once per context.

## Beans Created

### FeatureDispatcher

A singleton `FeatureDispatcher` bean that resolves feature proxies.

- **Type**: `com.flagzen.FeatureDispatcher`
- **Scope**: Singleton
- **Lazy Init**: No (created eagerly during auto-configuration)
- **Condition**: `@ConditionalOnMissingBean` — if you register your own `FeatureDispatcher` bean, the auto-configuration bean is skipped

### Feature Proxy Beans

For each `@Feature` interface discovered, a Spring bean is registered with:

- **Type**: The feature interface class
- **Scope**: Singleton
- **Lazy Init**: No. Each proxy bean is a non-lazy singleton `FactoryBean`, so it is created during context refresh. The proxy object itself comes from `FactoryBean.getObject()`, which Spring calls the first time the bean is injected or looked up
- **Name**: Decapitalized interface name (e.g., `CheckoutFlow` → `checkoutFlow`). When two features share a simple name, features are processed in fully qualified name order; the first keeps the short name and the others are registered under their fully qualified class name (e.g., `com.example.beta.Checkout`)
- **Dispatcher**: Resolved by type, so any single `FeatureDispatcher` bean works, whatever its bean name
- **Instance**: Resolved via `FeatureDispatcher.resolve(featureType)` on first access

## FlagProvider Detection

The auto-configuration looks for a `FlagProvider` bean in the Spring context:

1. If a `FlagProvider` bean is found: use it to create `FeatureDispatcher`
2. If no `FlagProvider` is found: use `InMemoryFlagProvider` (all flags return empty)

### Explicit FlagProvider

Register a `FlagProvider` bean to use a specific flag source:

```java
@Configuration
public class FlagConfig {
    @Bean
    public FlagProvider flagProvider() {
        return new EnvironmentVariableFlagProvider.builder()
            .parser(FlagKeyParsers.screamingSnakeCase("FLAGZEN_"))
            .format(FlagKeyFormats.kebabCase())
            .build();
    }
}
```

The `FlagZenAutoConfiguration` will automatically use this provider.

### Multiple Providers

The auto-configuration does not use `ServiceLoader` to find a `FlagProvider`. It only looks at beans in the Spring context. If the context holds more than one `FlagProvider` bean and none is `@Primary`, Spring cannot pick one and fails to create the dispatcher with a `NoUniqueBeanDefinitionException` (standard Spring behavior for `ObjectProvider.getIfAvailable()`). Mark one bean `@Primary` (see Troubleshooting) or define only one.

## Feature Injection

With auto-configuration enabled, inject feature proxies directly into Spring beans:

```java
@Service
public class OrderService {
    private final CheckoutFlow checkoutFlow;
    private final DarkMode darkMode;

    public OrderService(CheckoutFlow checkoutFlow, DarkMode darkMode) {
        this.checkoutFlow = checkoutFlow;
        this.darkMode = darkMode;
    }

    public void processOrder() {
        String result = checkoutFlow.execute();
        String theme = darkMode.theme();
        // ...
    }
}
```

Or with field injection:

```java
@Controller
public class UIController {
    @Autowired
    private CheckoutFlow checkoutFlow;

    @Autowired
    private DarkMode darkMode;

    @GetMapping("/checkout")
    public String checkout() {
        return checkoutFlow.execute();
    }
}
```

## Customizing the Dispatcher

To use a custom `FeatureDispatcher` implementation or configuration, register your own bean:

```java
@Configuration
public class FlagConfig {
    @Bean
    public FeatureDispatcher featureDispatcher(FlagProvider provider) {
        // Custom dispatcher with specialized logic
        return new CustomFeatureDispatcher(provider);
    }
}
```

The auto-configuration's `@ConditionalOnMissingBean` ensures your custom bean is used instead.

## Dispatch Hooks (v2.0.0)

The auto-configured `FeatureDispatcher` picks up hook beans:

- Every `DispatchHook` bean is registered on the dispatcher. Registration order follows Spring ordering (`@Order` or `Ordered`), not bean declaration order
- One optional `HookFailureHandler` bean replaces the default logging failure handler
- Without hook beans, the dispatcher behaves exactly as in v1.1.x

```java
@Bean
@Order(1)
DispatchHook loggingHook() {
    return event -> log.info("flag {} -> {}", event.featureKey(), event.variantValue());
}

@Bean
HookFailureHandler hookFailureHandler() {
    return (hook, event, failure) -> log.error("hook {} failed", hook.getClass().getName(), failure);
}
```

If you define your own `FeatureDispatcher` bean, the auto-configuration backs off and registers no hooks. Build your dispatcher with `FlagZen.dispatcher(...)` and the hooks yourself. See [How to Observe and Analyze Flag Usage with Hooks](../how-to/hooks.md).

## Evaluation Context

The auto-configured `FeatureDispatcher` also picks up the ambient context sources:

- Every `ContextAccessor` bean is registered on the dispatcher. The dispatcher consults the accessors on each feature call by ascending `priority()`, so Spring ordering does not matter
- An `EvaluationContext` bean becomes the dispatcher's default context: the last resort after a bound context, the accessors, and the scoped `FlagContext.run(...)` context

The rule for the `EvaluationContext` bean is Spring's standard rule for a single injection point:

| `EvaluationContext` beans in the context | Default context |
| --- | --- |
| None | No default context |
| Exactly one | That bean |
| Several, one marked `@Primary` | The `@Primary` bean |
| Several, none marked `@Primary` | Startup fails with `NoUniqueBeanDefinitionException`, which names the candidates |

Every `EvaluationContext` bean counts. Do not expose an `EvaluationContext` bean for another purpose unless it is also meant as the FlagZen default context.

```java
@Bean
ContextAccessor requestContextAccessor() {
    return new ContextAccessor() {
        @Override
        public Optional<EvaluationContext> getContext() {
            RequestAttributes request = RequestContextHolder.getRequestAttributes();
            if (request == null) {
                return Optional.empty(); // not on a request thread
            }
            String user = (String) request.getAttribute("userId", RequestAttributes.SCOPE_REQUEST);
            return Optional.ofNullable(user)
                    .map(id -> EvaluationContext.builder().targetingKey(id).build());
        }

        @Override
        public int priority() {
            return 0;
        }
    };
}

@Bean
EvaluationContext flagZenDefaultContext() {
    return EvaluationContext.builder().attribute("region", "eu-west").build();
}
```

An accessor that throws, or returns `null` instead of `Optional.empty()`, fails the feature call. See [Context Accessors and the Default Context](feature-dispatcher.md#context-accessors-and-the-default-context).

If you define your own `FeatureDispatcher` bean, the auto-configuration backs off and registers no accessors and no default context. Configure them on your dispatcher with `FlagZen.dispatcher(...)`.

## Conditional Beans

All beans are conditional on the presence of `FeatureDispatcher` on the classpath:

```java
@ConditionalOnClass(FeatureDispatcher.class)
public class FlagZenAutoConfiguration { ... }
```

If `flagzen-core` is not on the classpath, auto-configuration is skipped entirely.

## Disabling Auto-Configuration

To disable auto-configuration entirely:

```properties
spring.autoconfigure.exclude=com.flagzen.spring.FlagZenAutoConfiguration
```

Or in `@SpringBootTest`:

```java
@SpringBootTest(
    excludeAutoConfiguration = FlagZenAutoConfiguration.class
)
class MyTest { ... }
```

## Configuration Properties

FlagZen auto-configuration does not currently expose configuration properties. Configuration is done via:

- Explicit `FlagProvider` bean registration (recommended)
- Environment variables (for `EnvironmentVariableFlagProvider`)
- Java system properties (if using a custom provider)

Future releases may add properties like `flagzen.fallback-strategy` or `flagzen.context-timeout`.

## Spring Integration Example

Complete example with Spring Boot:

```gradle
dependencies {
    implementation("org.springframework.boot:spring-boot-starter-web:3.0.0")
    implementation("com.flagzen:flagzen-spring:2.0.0")
    implementation("com.flagzen:flagzen-env:2.0.0")
}
```

```java
@Feature("checkout-flow")
public interface CheckoutFlow {
    String execute();
}

@Variant(value = "CLASSIC", of = CheckoutFlow.class)
public class ClassicCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "classic"; }
}

@Variant(value = "PREMIUM", of = CheckoutFlow.class)
public class PremiumCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "premium"; }
}

@Configuration
public class FlagConfig {
    @Bean
    public FlagProvider flagProvider() {
        return new EnvironmentVariableFlagProvider.builder()
            .parser(FlagKeyParsers.screamingSnakeCase("FLAGZEN_"))
            .format(FlagKeyFormats.kebabCase())
            .build();
    }
}

@Service
public class OrderService {
    private final CheckoutFlow checkout;

    public OrderService(CheckoutFlow checkout) {
        this.checkout = checkout;
    }

    public void processOrder() {
        String result = checkout.execute();
        System.out.println("Using: " + result);
    }
}

@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        // With env var: FLAGZEN_CHECKOUT_FLOW=PREMIUM
        // OrderService will inject PremiumCheckout
        SpringApplication.run(Application.class, args);
    }
}
```

## Testing with Spring Boot

Use `@SpringBootTest` with `FlagZenExtension`:

```java
@SpringBootTest
@ExtendWith(FlagZenExtension.class)
class OrderServiceTest {

    @Autowired
    private OrderService orderService;

    @Test
    @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
    void testClassicCheckout() {
        orderService.processOrder();
        // Verifies behavior with CLASSIC variant
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void testPremiumCheckout() {
        orderService.processOrder();
        // Verifies behavior with PREMIUM variant
    }
}
```

## Troubleshooting

### "No FlagProvider bean found" Warning

```
WARN ... No FlagProvider bean found; activating InMemoryFlagProvider fallback (dev/test only)
```

**Cause**: No `FlagProvider` bean is registered in the Spring context. FlagZen does not look for providers anywhere else.

**Fix**: Register a `FlagProvider` bean explicitly (see "Explicit FlagProvider" section above).

### Feature Proxy Not Injected

**Symptom**: `NoSuchBeanDefinitionException` or bean not found when autowiring a feature interface.

**Causes**:

1. Feature interface is not in the classpath (missing dependency)
2. Annotation processor did not generate metadata (missing `annotationProcessor` dependency in build)
3. Auto-configuration is disabled (check `spring.autoconfigure.exclude`)

**Fix**: Verify `annotationProcessor("com.flagzen:flagzen-core:2.0.0")` is in your build.gradle.

### Multiple FlagProvider Beans

**Symptom**: `NoUniqueBeanDefinitionException` when multiple `FlagProvider` beans are registered.

**Fix**: Annotate your primary `FlagProvider` bean with `@Primary`:

```java
@Configuration
public class FlagConfig {
    @Bean
    @Primary
    public FlagProvider primaryProvider() { ... }

    @Bean
    public FlagProvider secondaryProvider() { ... }
}
```

## Related

- `FeatureDispatcher` — resolves feature proxies
- `FlagProvider` SPI — pluggable flag source
- `flagzen-env` — environment variable provider
- `FlagZenExtension` — testing support
