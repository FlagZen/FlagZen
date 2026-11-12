# How to Connect to LaunchDarkly

Bridge FlagZen to LaunchDarkly's feature flag platform.

## Goal

Use LaunchDarkly as your FlagZen flag source with native typed resolution and full evaluation context support.

## Prerequisites

- FlagZen basics: `@Feature`, `@Variant`, `FeatureDispatcher`
- LaunchDarkly account with an SDK key
- LaunchDarkly Java Server SDK 7.x

## Steps

### 1. Add the dependency

```gradle
dependencies {
    implementation("com.flagzen:flagzen-launchdarkly:2.0.0")
    implementation("com.launchdarkly:launchdarkly-java-server-sdk:7.13.1")
}
```

`flagzen-launchdarkly` does not expose the LaunchDarkly SDK to your compile classpath. Declare the SDK yourself, because you create the `LDClient`. Use the 7.x line the adapter is built against.

### 2. Create the LaunchDarkly client

```java
LDClient ldClient = new LDClient("sdk-your-key");
```

The client connects to LaunchDarkly and streams flag updates. See the [LaunchDarkly Java SDK docs](https://docs.launchdarkly.com/sdk/server-side/java) for configuration options.

### 3. Bridge to FlagZen

Wrap the client with `LaunchDarklyFlagProvider`:

```java
FlagProvider provider = LaunchDarklyFlagProvider.create(ldClient);
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class);
```

### 4. Resolve flags with evaluation context (optional)

Pass targeting context for personalized flag resolution:

```java
EvaluationContext context = EvaluationContext.builder()
    .targetingKey("user-7291")
    .attribute("plan", "enterprise")
    .attribute("age", 32)
    .build();

Optional<String> value = provider.getString("checkout-flow", context);
```

The adapter maps the targeting key to the `LDContext` key and attributes to custom `LDValue` fields. It supports `String`, `Boolean`, `Integer`, `Long` and `Double` attribute values and skips other types with a warning. When no context is provided, an anonymous `LDContext` is used.

The attribute names `key`, `kind`, `anonymous` and `_meta` are reserved. LaunchDarkly treats them as built-in context fields, so the adapter throws `IllegalArgumentException` naming the attribute instead of letting it override the targeting key, kind or anonymous flag, or (for `_meta`) be silently dropped. Rename the attribute. `name` is allowed and becomes the context name.

### 5. Use typed flag resolution (optional)

The adapter delegates to LaunchDarkly's native typed methods, avoiding string round-tripping:

```java
Optional<Boolean> enabled = provider.getBoolean("dark-mode");
OptionalInt retries = provider.getInt("max-retries");
OptionalDouble ratio = provider.getDouble("sampling-ratio");
OptionalLong limit = provider.getLong("rate-limit");
```

Long and int values use LaunchDarkly's JSON value API. A whole number outside the `int` range (for example `5000000000`) resolves through `getLong` and is empty through `getInt`. This differs from OpenFeature, whose adapter reads integers as `int`. LaunchDarkly numbers are doubles, so whole numbers above 2^53 may lose precision (inference from the SDK's number model, not tested here).

### 6. Use with Spring Boot (optional)

Define the provider as a Spring bean:

```java
@Configuration
public class FlagsConfig {
    @Bean
    public FlagProvider flagProvider() {
        LDClient ldClient = new LDClient("sdk-your-key");
        return LaunchDarklyFlagProvider.create(ldClient);
    }
}
```

Spring auto-configuration detects it and registers all `@Feature` proxies as beans.

## How absence detection works

The adapter uses LaunchDarkly's evaluation reason to detect absent flags:

| Reason | Result | Why |
| ------ | ------ | --- |
| `FALLTHROUGH`, `TARGET_MATCH`, `RULE_MATCH` | Value returned | Real resolution |
| `OFF` | Off-variation value returned. Empty when the flag has no off variation | Deliberately configured off-value |
| `ERROR` (flag not found, malformed, etc.) | Empty | Evaluation failed |
| `PREREQUISITE_FAILED` | Off-variation value returned | LaunchDarkly serves the off variation when a prerequisite fails. Empty only when no variation index is served |

This means a flag that is turned OFF in LaunchDarkly still returns a value (the configured off-variation), which FlagZen dispatches on normally. The same holds when a prerequisite fails: the provider decides, and a value it deliberately serves counts as present. FlagZen's fallback applies only when LaunchDarkly has no value. A flag that serves JSON `null` has no string value, so `getString` returns empty and FlagZen's fallback applies.

## Result

FlagZen dispatches to variants based on flags from LaunchDarkly. All five types (string, boolean, int, long, double) are resolved natively without string parsing.

## See Also

- [How-to: Evaluation Context](evaluation-context.md) -- targeted flag resolution
- [How-to: Spring Boot Integration](spring-boot.md) -- register proxies as beans
- [How-to: OpenFeature](openfeature.md) -- vendor-neutral alternative
- [How-to: Custom Provider](custom-provider.md) -- implement your own flag source
