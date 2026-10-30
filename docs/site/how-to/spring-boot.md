# How to Integrate with Spring Boot

Inject feature flag proxies as Spring beans using auto-configuration.

## Goal

Make all `@Feature` proxies available for `@Autowired` injection in Spring components.

## Prerequisites

- Spring Boot 3.x
- FlagZen basics: `@Feature`, `@Variant`

## Steps

### 1. Add the dependency

```gradle
dependencies {
    implementation("com.flagzen:flagzen-spring:2.0.0")
    annotationProcessor("com.flagzen:flagzen-core:2.0.0")
}
```

### 2. Define your features and variants (as usual)

```java
@Feature("checkout-flow")
public interface CheckoutFlow {
    String execute();
}

@Variant(value = "STREAMLINED", of = CheckoutFlow.class)
public class StreamlinedCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "streamlined"; }
}
```

### 3. Inject into your Spring components

```java
@Service
public class OrderService {
    @Autowired
    private CheckoutFlow checkoutFlow;

    public String process() {
        return checkoutFlow.execute();
    }
}
```

The auto-configuration scans for all `@Feature`-annotated interfaces and registers generated proxies as Spring beans.

### 4. (Optional) Define a custom FlagProvider bean

By default, the auto-configuration uses an in-memory provider (safe for development, but returns empty for all flags). To use environment variables or a custom provider, define a `FlagProvider` bean:

```java
@Configuration
public class FlagsConfig {
    @Bean
    public FlagProvider flagProvider() {
        return new EnvironmentVariableFlagProvider();
    }
}
```

The auto-configuration detects your `FlagProvider` bean and uses it for all proxies.

### 5. (Optional) Use profile-based configuration

Define different providers per environment:

```java
@Configuration
@Profile("production")
public class ProdFlagsConfig {
    @Bean
    public FlagProvider flagProvider() {
        return new EnvironmentVariableFlagProvider();
    }
}

@Configuration
@Profile("test")
public class TestFlagsConfig {
    @Bean
    public FlagProvider flagProvider() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "STREAMLINED");
        return provider;
    }
}
```

### 6. (Optional) Override the FeatureDispatcher bean

If you need custom dispatcher logic, define your own `FeatureDispatcher` bean:

```java
@Configuration
public class FlagsConfig {
    @Bean
    public FlagProvider flagProvider() { ... }

    @Bean
    public FeatureDispatcher featureDispatcher(FlagProvider provider) {
        return FlagZen.dispatcher(c -> c.provider(provider));
    }
}
```

The auto-configuration backs off when it detects your custom bean. It then registers no
hooks: add them to your dispatcher yourself with `.hook(...)`.

### 7. (Optional) Register dispatch hooks

Every `DispatchHook` bean is registered on the auto-configured dispatcher, in Spring order
(`@Order` or `Ordered`). One optional `HookFailureHandler` bean replaces the default
logging failure handler:

```java
@Bean
@Order(1)
DispatchHook loggingHook() {
    return event -> log.info("flag {} -> {}", event.featureKey(), event.variantValue());
}
```

See [How to Observe Flag Usage with Hooks](hooks.md) for what the events contain.

### 8. (Optional) Use another feature inside a variant

FlagZen creates variants itself, with their no-arg constructor, so variants are not Spring
beans and receive no injection. To use a second feature inside a variant, see
[How to Use a Feature Inside a Variant](feature-composition.md#4b-install-the-dispatcher-spring-boot).

## Result

Feature proxies are available as Spring beans throughout your application context. The dispatcher is shared across all injected proxies, ensuring consistent flag resolution.

## See Also

- [Reference: FlagZenAutoConfiguration](../reference/spring-auto-configuration.md) — auto-configuration entry point
- [How-to: Environment Variables](environment-variables.md) — configure flag sources
- [How-to: Custom Provider](custom-provider.md) — implement your own flag source
- [How-to: Use a Feature Inside a Variant](feature-composition.md) — combine two flags
- [How-to: OpenFeature Integration](openfeature.md) — connect to LaunchDarkly, Flagd, etc.
