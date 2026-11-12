# How to Use Evaluation Context for Targeting

Pass user or segment attributes to your flag provider for personalized variant resolution.

## Goal

Enable context-aware flag dispatch: resolve different variants based on user ID, plan, locale, or other attributes.

## Prerequisites

- FlagZen basics: `@Feature`, `@Variant`, `FeatureDispatcher`
- A flag provider that supports context-aware resolution (e.g., OpenFeature, custom provider)

## Steps

### 1. Build an EvaluationContext

Create a context with a targeting key and attributes:

```java
EvaluationContext context = EvaluationContext.builder()
    .targetingKey("user-7291")
    .attribute("plan", "enterprise")
    .attribute("locale", "en-US")
    .attribute("country", "US")
    .build();
```

- `targetingKey`: Primary identifier (user ID, account ID, etc.)
- `attribute`: Arbitrary targeting metadata

### 2. Bind the context to a proxy

Pass the context to `resolve()`. The returned proxy is bound to it:

```java
CheckoutFlow checkout = dispatcher.resolve(CheckoutFlow.class, context);
checkout.execute(); // the provider receives getString("checkout-flow", context)
```

Every call on `checkout` passes `context` to the flag provider, on any thread. Each call to `resolve(type, context)` returns a new proxy, so proxies for different users coexist safely. `resolve()` never sets `FlagContext`: the context applies to that proxy only.

### 3. Use FlagContext for thread-scoped context (optional)

For request-scoped targeting in web applications, use `FlagContext.run()`:

```java
@RestController
public class CheckoutController {
    @Autowired
    private CheckoutFlow checkoutFlow;

    @PostMapping("/checkout")
    public String checkout(@RequestParam String userId) {
        EvaluationContext context = EvaluationContext.builder()
            .targetingKey(userId)
            .attribute("plan", getUserPlan(userId))
            .build();

        return FlagContext.run(context, () -> {
            // All flag resolutions within this block use the context
            return checkoutFlow.execute();
        });
    }
}
```

`FlagContext.run()` sets the context in thread-local storage for the duration of the block. The injected `checkoutFlow` proxy reads it on every call, so one singleton proxy serves every request. The context does not follow work handed to another thread or executor: call `FlagContext.run()` again on that thread, or bind the context with `resolve(type, context)`.

`FlagContext.set()` and `FlagContext.clear()` are deprecated for removal in 3.0.0. An unscoped context stays on a pooled thread and leaks into the next request that thread serves. Use `FlagContext.run()`.

### 4. Access context from within your flag provider

If you implement a custom provider, retrieve the context:

```java
public class MyFlagProvider implements FlagProvider {
    @Override
    public Optional<String> getString(String key) {
        return Optional.of("STANDARD");
    }

    @Override
    public Optional<String> getString(String key, EvaluationContext context) {
        String userId = context.targetingKey();
        String plan = (String) context.attributes().get("plan");

        // Use userId and plan to decide variant
        if ("enterprise".equals(plan)) {
            return Optional.of("PREMIUM");
        }
        return Optional.of("STANDARD");
    }
}
```

### 5. (Optional) Use with Spring Boot

Combine with Spring auto-configuration for dependency injection:

```java
@Service
public class OrderService {
    @Autowired
    private CheckoutFlow checkoutFlow;

    @Autowired
    private UserRepository users;

    public String processOrder(String userId) {
        User user = users.findById(userId).orElseThrow();

        EvaluationContext context = EvaluationContext.builder()
            .targetingKey(userId)
            .attribute("plan", user.getPlan())
            .attribute("signup-date", user.getCreatedAt())
            .build();

        return FlagContext.run(context, () -> {
            return checkoutFlow.execute();
        });
    }
}
```

### 6. (Optional) Use with nested context blocks

A nested block replaces the outer context for its duration and restores it afterwards. The contexts are not merged:

```java
EvaluationContext userContext = EvaluationContext.builder()
    .targetingKey("user-123")
    .attribute("plan", "enterprise")
    .build();

EvaluationContext requestContext = EvaluationContext.builder()
    .targetingKey("request-456")
    .attribute("region", "eu")
    .build();

FlagContext.run(userContext, () -> {
    // user-123, enterprise plan applies here

    FlagContext.run(requestContext, () -> {
        // requestContext replaces userContext (no merge)
        // This block sees request-456, eu region, and no "plan" attribute
    });

    // Back to userContext (user-123, enterprise)
});
```

### 7. Know which context wins

When several sources are active, each call picks one context in this fixed order:

1. The context bound with `resolve(type, context)`
2. A `ContextAccessor` the dispatcher was built with (lowest `priority()` first)
3. The scoped context from `FlagContext.run()`
4. The dispatcher's default context

The chain runs at call time, on the calling thread. Contexts are never merged.

A bound context applies only to the proxy that `resolve(type, context)` returned. A feature
that a variant calls internally starts again at step 2. To target both flags, wrap the call
in `FlagContext.run(context, ...)`.

### 8. (Optional) Supply context from an ambient source or a default

Register a `ContextAccessor` when the context lives in an ambient source, such as the
current HTTP request. Set a default context for attributes that apply to every call, such
as the region:

```java
ThreadLocal<String> currentUser = new ThreadLocal<>(); // set by your request filter

FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c
    .provider(provider)
    .contextAccessor(new ContextAccessor() {
        @Override
        public Optional<EvaluationContext> getContext() {
            return Optional.ofNullable(currentUser.get())
                .map(user -> EvaluationContext.builder().targetingKey(user).build());
        }

        @Override
        public int priority() {
            return 0;
        }
    })
    .defaultContext(EvaluationContext.builder()
        .attribute("region", "eu-west")
        .build()));
```

The accessor runs on every call, on the calling thread, so a proxy resolved once still sees
each request's user. Return `Optional.empty()` when the source has no context. An accessor
that throws, or returns `null`, fails the feature call.

In Spring Boot, declare `ContextAccessor` beans and one `EvaluationContext` bean instead. See
[Spring Auto-Configuration](../reference/spring-auto-configuration.md#evaluation-context).

## Result

Flag resolution respects user attributes and context, enabling personalized feature rollouts, A/B testing, and segment-based feature control.

## See Also

- [Reference: EvaluationContext](../reference/flag-provider.md) — builder API
- [Reference: FlagContext](../reference/feature-dispatcher.md) — thread-scoped context
- [How-to: OpenFeature Integration](openfeature.md) — context-aware external provider
- [How-to: Custom Provider](custom-provider.md) — implement context-aware resolution
