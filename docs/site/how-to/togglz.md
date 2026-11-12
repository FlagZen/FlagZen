# How to Connect to Togglz

Bridge FlagZen to the Togglz feature toggle library.

## Goal

Use Togglz as your FlagZen flag source for boolean toggles and string-valued features.

## Prerequisites

- FlagZen basics: `@Feature`, `@Variant`, `FeatureDispatcher`
- Togglz 4.x configured with a `FeatureManager`
- Togglz features defined as Java enums

## Steps

### 1. Add the dependency

```gradle
dependencies {
    implementation("com.flagzen:flagzen-togglz:2.0.0")
    implementation("org.togglz:togglz-core:4.4.0")
}
```

`flagzen-togglz` does not expose Togglz to your compile classpath. Keep your own Togglz dependency (the adapter is built against Togglz Core 4.4.0).

### 2. Set up your Togglz features

Define features as Togglz enums (if you haven't already):

```java
import org.togglz.core.Feature;   // Togglz's Feature, not com.flagzen.Feature

public enum MyFeatures implements Feature {
    DARK_MODE,
    CHECKOUT_FLOW;
}
```

The FlagZen feature uses the Togglz feature name as its flag key:

```java
@Feature(value = "DARK_MODE", type = FeatureType.BOOLEAN)   // com.flagzen.Feature
public interface DarkMode {
    String theme();
}

@WhenTrue(of = DarkMode.class)
public class DarkTheme implements DarkMode {
    @Override
    public String theme() { return "dark"; }
}

@WhenFalse(of = DarkMode.class)
public class LightTheme implements DarkMode {
    @Override
    public String theme() { return "light"; }
}
```

### 3. Bridge to FlagZen

Wrap your `FeatureManager` with `TogglzFlagProvider`:

```java
FeatureManager featureManager = // your existing FeatureManager
FlagProvider provider = TogglzFlagProvider.create(featureManager);
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
DarkMode darkMode = dispatcher.resolve(DarkMode.class);
```

### 4. Resolve boolean flags

Boolean flags resolve through `FeatureManager.isActive`, so activation strategies (username, gradual rollout) and your configured `UserProvider` are honoured:

```java
Optional<Boolean> enabled = provider.getBoolean("DARK_MODE");
```

Feature key lookup is case-insensitive: `"dark_mode"`, `"Dark_Mode"`, and `"DARK_MODE"` all resolve to the same Togglz feature. Lookup also maps `-` to `_`, so the kebab-case key `"dark-mode"` resolves to `DARK_MODE`.

### 5. Use string values via strategy parameters (optional)

Togglz is primarily a boolean toggle system, but you can attach string values using parameters on the feature state. Set a parameter named `"value"` on an enabled feature:

```java
FeatureState state = new FeatureState(MyFeatures.CHECKOUT_FLOW, true);
state.setParameter("value", "PREMIUM");
featureManager.setFeatureState(state);
```

Then resolve it:

```java
Optional<String> variant = provider.getString("CHECKOUT_FLOW");
// Returns Optional.of("PREMIUM")
```

If no `"value"` parameter is set, an active feature serves `"true"`.

A feature that is **not active** (`FeatureManager.isActive` is false) serves nothing: `getString` and the numeric getters return empty, even when a `"value"` parameter is set, and FlagZen applies the feature's fallback (default variant, else its `FallbackStrategy`). If you set a strategy ID on the state, it must name a strategy registered with Togglz. An unknown strategy makes the feature inactive.

### 6. Use numeric values (optional)

Numeric types (`getInt`, `getLong`, `getDouble`) work by parsing the string value, so they follow the same rule: a feature that is not active serves nothing. Set a numeric `"value"` parameter:

```java
state.setParameter("value", "42");
featureManager.setFeatureState(state);

OptionalInt retries = provider.getInt("CHECKOUT_FLOW");
// Returns OptionalInt.of(42)
```

### 7. Use with Spring Boot (optional)

Define the provider as a Spring bean:

```java
@Configuration
public class FlagsConfig {
    @Bean
    public FlagProvider flagProvider(FeatureManager featureManager) {
        return TogglzFlagProvider.create(featureManager);
    }
}
```

Spring auto-configuration detects it and registers all `@Feature` proxies as beans.

## Limitations

### No explicit evaluation context

Togglz manages user context through its own `UserProvider` mechanism (thread-local). FlagZen's explicit `EvaluationContext` parameter cannot be mapped to Togglz's model.

Context-aware methods (`getString(key, ctx)`, `getBoolean(key, ctx)`) delegate to their non-context versions. The `EvaluationContext` parameter is ignored. An INFO log is emitted on the first context-aware call:

> TogglzFlagProvider does not support explicit EvaluationContext. Configure a Togglz UserProvider for user targeting.

If you need user targeting with Togglz, configure a `UserProvider` in your application as you normally would with Togglz.

### Boolean-first design

Togglz was designed as a boolean toggle library. String, int, long, and double resolution all depend on the `"value"` strategy parameter convention. If your use case is primarily typed dispatch with multiple variants, consider [LaunchDarkly](launchdarkly.md) or [OpenFeature](openfeature.md) instead.

## Result

FlagZen dispatches to variants based on Togglz feature state. Boolean toggles work natively. String and numeric values use the strategy parameter convention.

## See Also

- [How-to: Spring Boot Integration](spring-boot.md) -- register proxies as beans
- [How-to: LaunchDarkly](launchdarkly.md) -- full typed resolution with evaluation context
- [How-to: OpenFeature](openfeature.md) -- vendor-neutral alternative
- [How-to: Custom Provider](custom-provider.md) -- implement your own flag source
