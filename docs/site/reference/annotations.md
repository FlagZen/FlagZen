# Annotations Reference

Complete reference for all FlagZen annotations.

## `@Feature`

Marks a Java interface as a feature flag dispatch point. The annotation processor generates a proxy class that delegates method calls to the active variant implementation.

### Attributes

| Attribute  |        Type        |   Default   |                                      Description                                      |
| ---------- | ------------------ | ----------- | ------------------------------------------------------------------------------------- |
| `value`    | `String`           | required    | The flag key used to resolve the active variant. Must be a non-empty string.          |
| `type`     | `FeatureType`      | `STRING`    | The type of flag value used to dispatch variants. Must match the variant value types. |
| `fallback` | `FallbackStrategy` | `EXCEPTION` | Strategy when no variant matches the flag value.                                      |

### Constraints

- Must be applied to an interface, not a class
- The interface must be public
- The interface must not declare type parameters (`interface F<T>` is a compile error); its methods may be generic
- The proxy implements every abstract and default method the interface declares or inherits from its super-interfaces, with the exact signature (generic types, arrays, varargs, `throws` clauses); default methods are delegated to the active variant, and static methods are left alone
- The interface package becomes the package for the generated proxy class
- The interface may be nested in another type; the generated classes are then named after the whole enclosing chain, for example `Features_Checkout_FlagZenProxy` for `Features.Checkout`
- All `@Variant` implementations must have `of = <this interface class>`
- All variant values must match the declared `type`

### Example

```java
@Feature("checkout-flow")
public interface CheckoutFlow {
    String execute();
}

@Feature(value = "max-retries", type = FeatureType.INT)
public interface RetryStrategy {
    int getMaxRetries();
}

@Feature(value = "dark-mode", type = FeatureType.BOOLEAN, fallback = FallbackStrategy.NOOP)
public interface DarkMode {
    String theme();
}
```

## `@Variant`

Maps one or more flag values to a variant implementation class. A feature requires at least one `@Variant` unless a `@DefaultVariant` is defined.

### Attributes

|   Attribute    |     Type     |       Default        |                                                           Description                                                            |
| -------------- | ------------ | -------------------- | -------------------------------------------------------------------------------------------------------------------------------- |
| `value`        | `String[]`   | `{}`                 | String variant value(s) for `STRING`-type features. Auto-wraps scalars to single-element arrays.                                 |
| `intValue`     | `int[]`      | `{}`                 | Integer variant value(s) for `INT`-type features. Auto-wraps scalars.                                                            |
| `longValue`    | `long[]`     | `{}`                 | Long variant value(s) for `LONG`-type features. Auto-wraps scalars.                                                              |
| `doubleValue`  | `CloseTo[]`  | `{}`                 | Double variant value(s) with approximate matching for `DOUBLE`-type features.                                                    |
| `booleanValue` | `boolean[]`  | `{}`                 | Boolean variant value for `BOOLEAN`-type features: `booleanValue = true`. Empty means not set.                                   |
| `of`           | `Class<?>`   | `void.class`         | The feature interface this variant belongs to. Required.                                                                         |
| `when`         | `@Condition` | `@Condition` (empty) | Condition predicate for conditional dispatch. See [`@Condition`](#condition) below.                                              |
| `order`        | `int`        | `Integer.MAX_VALUE`  | Evaluation order (ascending, first match wins). Required when mixing exact matches + conditions, or with two or more conditions. |

### Constraints

- Must be applied to a class (not an interface)
- The class must implement the interface specified in `of`
- For value-based variants: at least one value array must be non-empty
- For condition-based variants: `when` must reference a non-sentinel `@Condition`
- `when` and `order` are not available to a variant contributed from another module: see below
- All value types must match the feature's declared `type`: a value attribute of another type is a compile error, also beside the matching one
- Variant values must be unique across all `@Variant` annotations for the same feature
- No two variants may share the same `order` value within a feature
- A feature with any `when` condition dispatches in `order` (ascending, first match wins)
- When a feature mixes exact matches and conditions, or declares two or more conditions, every variant must declare `order` -- a compile error names each one that does not. A single condition needs no `order`
- Must be a concrete class or record FlagZen can construct through a generated `X::new`: not abstract, not an enum or interface, not private (nor nested in a private class), static when nested, and with a non-private no-arg constructor. A violation is one compile error on the class. The same holds for `@DefaultVariant`, `@WhenTrue` and `@WhenFalse` classes

### Condition and order are same-module only (2.0.0)

A feature that selects its variants by `when` or `order` has its variants **and** their
predicates baked into its generated proxy when its own module is compiled. That proxy
never reads a variant map, so a variant compiled in another module could never be
evaluated. Two rules follow, both enforced at startup with a `FlagZenException` that
names the contributing class, the feature, its flag key and the value:

- A variant of a condition- or `order`-based feature must live in **the module that owns
  the feature**.
- A variant compiled in another module **may not declare `order` or `when`**. A
  cross-module contribution travels as a variant value and a supplier, which can carry
  neither.

The remedies the message offers are the two above: move the class into the feature's own
module, or remove `order` and `when` so the feature dispatches by variant value alone.
An ordered variant living in its own feature's module is unaffected.

### A variant may be package-private, wherever it lives (2.0.0)

A `@Variant` class does not have to be `public`. Keeping it package-private is the point
of the annotation for many libraries: the implementation is a detail no consumer can
import or subclass. All three placements work, and none of them forces you to widen the
class:

| Where the variant lives | Package-private is fine | How its supplier reaches dispatch |
| --- | --- | --- |
| The feature's own package | yes | baked into the feature's generated metadata |
| Another package of the feature's own module | yes, for a value-dispatched feature | its own generated `VariantContribution` |
| Another module | yes | its own generated `VariantContribution` |

The generated metadata of a feature carries suppliers only for the variants the feature's
own package can actually reference — its package-mates, and any variant that is public
through every enclosing type. A top-level package-private variant in another package is
served entirely by the contribution generated in **its own** package, where the class is
visible. Before 2.0.0 that arrangement did not compile at all: the processor emitted a
supplier for the invisible class into the feature's package and `javac` rejected its own
generated file, leaving the author to widen the class to `public` or move it.

One consequence worth knowing when you repackage: for such a variant the contribution is
the only route. A build that strips
`META-INF/services/com.flagzen.spi.VariantContribution` — some shading and fat-jar
configurations do — loses it, and the flag value fails to match at dispatch. Variants the
feature's own package can reference are carried by both routes and survive that.

Three placements are still refused: a `@DefaultVariant` in another package must be
visible to the feature's package; a variant of a condition- or `order`-based feature must
live in the feature's own module (above); and such a variant must also be visible to the
feature's package -- `public` through every enclosing type, or in the feature's package --
because the feature's generated proxy constructs it directly. The last one is a compile
error on the variant that names the feature's package.

### Compile-Time Validation

The annotation processor validates:

- Feature interface exists and is properly annotated
- Variant class implements the feature interface
- Value type matches feature type declaration
- No duplicate values across variants for the same feature
- No mismatch between feature type and variant value type

### Examples

**String variant (single value)**

```java
@Variant(value = "CLASSIC", of = CheckoutFlow.class)
public class ClassicCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "classic"; }
}
```

**String variant (multiple values)**

```java
@Variant(value = {"CLASSIC", "LEGACY"}, of = CheckoutFlow.class)
public class ClassicCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "classic"; }
}
```

**Integer variant (array)**

```java
@Variant(intValue = {3, 5}, of = RetryStrategy.class)
public class ConservativeRetry implements RetryStrategy {
    @Override
    public int getMaxRetries() { return 3; }
}
```

**Condition-based variant**

```java
@Variant(when = @Condition(matches = HighRetryRange.class), of = RetryStrategy.class, order = 2)
public class AggressiveRetry implements RetryStrategy {
    @Override
    public void execute(Request req) { /* retry aggressively */ }
}
```

## `@Condition`

Specifies a condition predicate for conditional variant dispatch. Used exclusively inside `@Variant(when = ...)`.

### Attributes

|  Attribute   |    Type    |              Default               |                                                 Description                                                 |
| ------------ | ---------- | ---------------------------------- | ----------------------------------------------------------------------------------------------------------- |
| `matches`    | `Class<?>` | `Condition.Sentinel.class` (none)  | Predicate class that must match the flag value. Must implement the JDK predicate type for the feature type. |
| `notMatches` | `Class<?>` | `Condition.Sentinel.class` (none)  | Predicate class that must NOT match. Mutually exclusive with `matches`.                                     |

### Predicate type matching

The predicate class must implement the JDK functional interface matching the feature's declared type:

| `@Feature(type = ...)` | Required predicate interface |
| --- | --- |
| `STRING` (default) | `java.util.function.Predicate<String>` |
| `INT` | `java.util.function.IntPredicate` |
| `LONG` | `java.util.function.LongPredicate` |
| `DOUBLE` | `java.util.function.DoublePredicate` |
| `BOOLEAN` | `java.util.function.Predicate<Boolean>` |

The class may implement the interface directly or inherit it from a superclass. A
`Predicate` with another type argument, such as `Predicate<Integer>` on a `STRING`
feature, is a compile error.

### Constraints

- `matches` and `notMatches` are mutually exclusive -- specifying both is a compile error
- The predicate class must be assignable to the predicate interface for the feature type, including its type argument
- The predicate class must be a concrete top-level or static nested class, not private and not nested in a private class
- The predicate class must have a no-arg constructor that declares no checked exception
- The predicate class and its no-arg constructor must be accessible from the feature's package: public, or in that same package
- Used only inside `@Variant(when = ...)` -- not standalone on classes
- When `FallbackStrategy.REQUIRED` is used with conditions, `@DefaultVariant` is required at compile time (predicate completeness cannot be verified statically)
- When `FallbackStrategy.REQUIRED` is used and the variants live in other modules, declare the feature cross-module -- see [Cross-module variants](#cross-module-variants) -- otherwise the coverage check cannot pass in the feature's own build

### Predicate lifecycle

- Instantiated once via `new` at proxy construction time (no reflection)
- Stored as a `final` field in the generated proxy
- Reused for every dispatch call (must be stateless or thread-safe)
- Exceptions from `predicate.test()` propagate directly to the caller (not caught by FlagZen)

### Examples

```java
// String predicate: matches flag values starting with "enterprise-"
public class EnterprisePrefix implements Predicate<String> {
    @Override
    public boolean test(String value) {
        return value != null && value.startsWith("enterprise-");
    }
}

// Int predicate: matches retry counts >= 7
public class HighRetryRange implements IntPredicate {
    @Override
    public boolean test(int value) {
        return value >= 7;
    }
}

// Negation: activate when predicate does NOT match
@Variant(when = @Condition(notMatches = LowValue.class), of = PricingStrategy.class, order = 1)
public class PremiumPricing implements PricingStrategy { ... }
```

## `@DefaultVariant`

Marks a variant as the fallback when no flag value matches any `@Variant` annotation. At most one `@DefaultVariant` per feature.

### Attributes

| Attribute |    Type    |   Default    |                           Description                            |
| --------- | ---------- | ------------ | ---------------------------------------------------------------- |
| `of`      | `Class<?>` | `void.class` | The feature interface this default variant belongs to. Required. |

### Constraints

- Must be applied to a class implementing the feature interface
- At most one per feature
- Cannot be used with `@Variant` on the same class
- Answers every unmatched value under `EXCEPTION` (default) and `REQUIRED`; under `REQUIRED` it is what lets a feature whose declared values are not all implemented pass the coverage check

### Example

```java
@Feature("checkout-flow")
public interface CheckoutFlow {
    String execute();
}

@DefaultVariant(of = CheckoutFlow.class)
public class SafeCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "safe"; }
}
```

When `checkout-flow` flag is absent or unrecognized, `SafeCheckout` handles the request.

## `@WhenTrue` / `@WhenFalse`

Convenience annotations for `BOOLEAN`-type features. Equivalent to `@Variant(booleanValue = true)` and `@Variant(booleanValue = false)` respectively.

### Attributes

| Attribute |    Type    |   Default    |                                                         Description                                                         |
| --------- | ---------- | ------------ | --------------------------------------------------------------------------------------------------------------------------- |
| `of`      | `Class<?>` | `void.class` | The boolean feature interface this variant belongs to. Optional when the class implements exactly one `@Feature` interface. |

### Constraints

- Can only be used on variants of `BOOLEAN`-type features
- Feature's `type` attribute must be `FeatureType.BOOLEAN`
- Each boolean feature needs exactly one `@WhenTrue` and optionally one `@WhenFalse`
- Without `of`, the class must implement exactly one `@Feature` interface; otherwise the processor reports that the annotation must name its feature

### Example

```java
@Feature(value = "dark-mode", type = FeatureType.BOOLEAN)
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

## `@CloseTo`

Specifies a double variant value with approximate matching. Used within `@Variant(doubleValue = {...})`.

### Attributes

| Attribute |   Type   | Default  |                                        Description                                        |
| --------- | -------- | -------- | ----------------------------------------------------------------------------------------- |
| `value`   | `double` | required | The double value to match against.                                                        |
| `delta`   | `double` | `1e-10`  | The maximum absolute difference for a match. Accepts values like `0.01` for 1% tolerance. |

### Constraints

- Can only be used in `@Variant(doubleValue = {...})`
- Feature type must be `FeatureType.DOUBLE`
- `delta` must not be negative -- a compile error, because no distance is below a negative delta
- Neither `value` nor `delta` may be `NaN` -- a compile error, because `NaN` matches no flag value consistently

### Example

```java
@Feature(value = "compression-ratio", type = FeatureType.DOUBLE)
public interface CompressionStrategy {
    double getRatio();
}

@Variant(doubleValue = {@CloseTo(value = 0.5, delta = 0.01)}, of = CompressionStrategy.class)
public class MediumCompression implements CompressionStrategy {
    @Override
    public double getRatio() { return 0.5; }
}

@Variant(doubleValue = {@CloseTo(value = 0.9, delta = 0.05)}, of = CompressionStrategy.class)
public class HighCompression implements CompressionStrategy {
    @Override
    public double getRatio() { return 0.9; }
}
```

If the `compression-ratio` flag is `0.49` or `0.51`, it matches the first variant (0.5 ± 0.01). If it is `0.88`, `0.89`, `0.90`, `0.91`, or `0.92`, it matches the second variant (0.9 ± 0.05).

## `FeatureType` Enum

Defines the type of flag value used to dispatch variants.

### Values

|   Value   |                         Description                          |                          Range                          |                  Example Variant                  |
| --------- | ------------------------------------------------------------ | ------------------------------------------------------- | ------------------------------------------------- |
| `STRING`  | Text-based flag values (default).                            | any string                                              | `@Variant(value = "PREMIUM")`                     |
| `INT`     | 32-bit signed integer flag values.                           | -2,147,483,648 to 2,147,483,647                         | `@Variant(intValue = 42)`                         |
| `LONG`    | 64-bit signed integer flag values.                           | -9,223,372,036,854,775,808 to 9,223,372,036,854,775,807 | `@Variant(longValue = 1000000000000L)`            |
| `BOOLEAN` | Boolean flag values (`true` or `false`).                     | `true`, `false`                                         | `@WhenTrue(of = Feature.class)`                   |
| `DOUBLE`  | 64-bit floating-point flag values with approximate matching. | IEEE 754 double range                                   | `@Variant(doubleValue = {@CloseTo(value = 0.5)})` |

## `FallbackStrategy` Enum

Defines the runtime behavior when no variant matches the flag value.

### Values

|         Value         |                Description                 |                                                                             Behavior                                                                              |
| --------------------- | ------------------------------------------ | ----------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `EXCEPTION` (default) | Throw an exception if no variant matches.  | Calls to the proxy throw `UnmatchedVariantException` if the flag value has no corresponding variant and no `@DefaultVariant` is defined. Fails loudly at runtime. |
| `REQUIRED`            | Every declared value must be served.       | Like `EXCEPTION`, and the build fails unless every `Variant` value has a variant or a `@DefaultVariant` (a warning when declared cross-module).                   |
| `NOOP`                | Silently do nothing if no variant matches. | Calls to the proxy return default values (null for objects, 0 for primitives, false for booleans). No exception. Used for optional features.                      |

### Usage

```java
// Strict: must have a matching variant or default
@Feature("checkout-flow")
public interface CheckoutFlow {
    String execute();
}

// Optional: missing variants are silently ignored
@Feature(value = "experimental-ui", fallback = FallbackStrategy.NOOP)
public interface ExperimentalUI {
    void render();
}
```

## Cross-module variants

For a step-by-step setup, see [How to Implement a Feature's Variants in Another Module](../how-to/cross-module-variants.md).

When a feature interface is published in one module and its `@Variant` implementations are compiled in others, that module's own build can no longer see them. For `FallbackStrategy.REQUIRED` this is fatal: the coverage check demands an implementation for every `Variant` enum value, and none of them are there.

Declare the arrangement and the check moves to startup. Two channels, either one is enough:

```java
// Per feature, on the interface that makes the promise
@Feature(value = "plan-tier", fallback = FallbackStrategy.REQUIRED)
@SuppressWarnings("flagzen:cross-module-variants")
public interface PlanTier {
    String execute();

    enum Variant { BASIC, PREMIUM }
}
```

```kotlin
// Per build, for a compilation that is cross-module throughout
tasks.withType<JavaCompile> {
    options.compilerArgs.add("-Aflagzen.crossModuleVariants=on")
}
```

What the declaration does:

| | Without the declaration | With the declaration |
| --- | --- | --- |
| REQUIRED value with no local `@Variant` | **Error** -- the module does not compile | **Warning** naming the values still owed; code generation continues |
| `flagzen:unused-variant` warning | one per unimplemented value | suppressed for that feature |
| Where coverage is proved | the feature's own `javac` run | application startup, over the assembled classpath |

What it does **not** do:

- It is per feature, read off the interface being validated. A sibling feature in the same module that declares nothing keeps its own compile-time coverage error.
- It is not a way to drop the REQUIRED promise. If a declared value is still unimplemented once the application starts, startup is **refused** with a message naming the flag key, the feature interface, the missing values and what the classpath did implement.
- It does not apply to `type = BOOLEAN`. A boolean feature's coverage is over `true`/`false`, which startup cannot re-check, so both variants (or a `@DefaultVariant`) are still required in its own module.
- It is not `flagzen:unused-variant`. That key keeps exactly its own meaning and never changes an error's severity.

## Compile-Time Validation Summary

The annotation processor performs these validations at compile time:

|                                          Check                                           |    Scope    |                                                   Failure                                                    |
| ---------------------------------------------------------------------------------------- | ----------- | ------------------------------------------------------------------------------------------------------------ |
| `@Feature` applied only to interfaces that are not private or nested in a private class  | per feature | Error: cannot apply to class                                                                                 |
| `@Variant` applied only to classes                                                       | per variant | Error: cannot apply to interface                                                                             |
| `@Variant` / `@DefaultVariant` names its feature in `of`                                 | per variant | Error: must name its feature                                                                                 |
| Variant or default class is constructible through `X::new`                               | per variant | Error: abstract, enum/interface, private, inner, no no-arg constructor, or one declaring a checked exception |
| Variant implements feature interface                                                     | per variant | Error: class does not implement feature                                                                      |
| All variant values match feature type                                                    | per variant | Error: type mismatch                                                                                         |
| No duplicate variant values                                                              | per feature | Error: duplicate value                                                                                       |
| Feature has at least one variant or default                                              | per feature | Error: no variants found (unless `@DefaultVariant`)                                                          |
| Boolean feature has `@WhenTrue` or `@DefaultVariant`                                     | per feature | Error: boolean feature with no true variant                                                                  |
| `@WhenTrue` / `@WhenFalse` only on `BOOLEAN` features                                    | per variant | Error: sugar targets a non-boolean feature                                                                   |
| `CloseTo` only in DOUBLE features                                                        | per variant | Error: type mismatch                                                                                         |
| Predicate type matches feature type                                                      | per variant | Error: predicate must implement `IntPredicate` (etc.)                                                        |
| Predicate is a static, accessible class with a no-arg constructor                        | per variant | Error: names the predicate class and the rule                                                                |
| `matches` and `notMatches` mutually exclusive                                            | per variant | Error: cannot specify both matches and notMatches                                                            |
| No duplicate `order` values                                                              | per feature | Error: duplicate order value                                                                                 |
| Every variant declares `order` when conditions mix with exact matches or with each other | per variant | Error: variant declares no order                                                                             |
| REQUIRED + conditions requires `@DefaultVariant`                                         | per feature | Error: `@DefaultVariant` required for condition features                                                     |
| REQUIRED covers every `Variant` enum value                                               | per feature | Error; warning if declared cross-module (see above)                                                          |
| `Variant` enum only on `STRING` features                                                 | per feature | Error: typed feature declares a `Variant` enum                                                               |

## Generated Code

For each `@Feature` interface, the annotation processor generates:

1. **Proxy class**: `{Feature}_FlagZenProxy` in the same package as the interface. This class is public with a package-private constructor and implements the feature interface.

2. **Metadata class**: `{Feature}_FlagZenMetadata` in the same package. This implements the `FeatureMetadata` SPI and is registered via `META-INF/services/com.flagzen.spi.FeatureMetadata`.

The proxy is discovered and instantiated by `FeatureDispatcher` via the metadata class.

## Best Practices

- **Use short, descriptive flag keys**: `checkout-flow`, `dark-mode`, not `cf`, `dm`, or `experimental_ui_v2_for_testing_only`
- **One feature per interface**: Do not combine multiple concerns in a single `@Feature` interface
- **Consistent variant naming**: Use SCREAMING_SNAKE_CASE for string variant values (e.g., `CLASSIC`, `PREMIUM`, `EXPERIMENTAL`)
- **Prefer `@DefaultVariant` over exceptions**: For optional features, define a sensible default rather than throwing on mismatch
- **Group variant implementations by package**: Keep all variants for a feature in the same package as the feature interface
- **Document variant semantics**: Add Javadoc explaining what each variant value means and when it is used
