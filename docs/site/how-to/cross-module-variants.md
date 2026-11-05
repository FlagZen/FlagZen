# How to Implement a Feature's Variants in Another Module

Publish a feature interface in one module and implement its variants in others.

## Goal

A shared `api` module declares the feature. Other modules, such as plugins, regional
editions or separately released JARs, each contribute variants. FlagZen merges every
contribution at startup and dispatches to it as if it were declared next to the feature.

```text
checkout-api            @Feature("checkout") interface Checkout
checkout-classic        @Variant("CLASSIC")  class ClassicCheckout  -> depends on checkout-api
checkout-express        @Variant("EXPRESS")  class ExpressCheckout  -> depends on checkout-api
application             depends on all three
```

## Prerequisites

- FlagZen 2.0.0 or later in **every** module, including the module that owns the
  feature. A feature compiled by an older FlagZen refuses contributions at startup.
- FlagZen basics: `@Feature`, `@Variant`, `@DefaultVariant`

## Steps

### 1. Declare the feature in the API module

```gradle
// checkout-api/build.gradle.kts
dependencies {
    implementation("com.flagzen:flagzen-core:2.0.0")
    annotationProcessor("com.flagzen:flagzen-core:2.0.0")
}
```

```java
@Feature("checkout")
public interface Checkout {
    enum Variant { CLASSIC, EXPRESS }

    String pay(int cents);
}
```

The `Variant` enum is optional. When present, startup admits only contributed values
that are constants of the enum.

### 2. Implement a variant in another module

The contributing module depends on the API module and runs the annotation processor too:

```gradle
// checkout-express/build.gradle.kts
dependencies {
    implementation(project(":checkout-api"))
    implementation("com.flagzen:flagzen-core:2.0.0")   // the module's own source imports @Variant
    annotationProcessor("com.flagzen:flagzen-core:2.0.0")
}
```

```java
@Variant(value = "EXPRESS", of = Checkout.class)
class ExpressCheckout implements Checkout {
    @Override
    public String pay(int cents) {
        return "express: " + cents;
    }
}
```

The processor generates a `VariantContribution` for the class in its own package and
registers it in `META-INF/services/com.flagzen.spi.VariantContribution`. The class can be
package-private, because only its own package refers to it.

### 3. (Optional) Contribute the default variant

A `@DefaultVariant` can also live in another module:

```java
@DefaultVariant(of = Checkout.class)
class ClassicCheckout implements Checkout {
    @Override
    public String pay(int cents) {
        return "classic: " + cents;
    }
}
```

A feature has at most one default across the whole classpath. Startup refuses a second
one and names both classes.

### 4. Put every module on the application classpath

```gradle
// application/build.gradle.kts
dependencies {
    implementation(project(":checkout-api"))
    implementation(project(":checkout-classic"))
    implementation(project(":checkout-express"))
}
```

Resolve the feature as usual. The dispatcher, and the Spring auto-configuration, build the
merged catalog when they start:

```java
Checkout checkout = dispatcher.resolve(Checkout.class);
```

### 5. (Optional) Keep a REQUIRED feature compiling

A `REQUIRED` feature must implement every `Variant` constant. When the implementations
live in other modules, the API module cannot see them, and its compilation fails.
Declare the feature cross-module to move this check to startup:

```java
@Feature(value = "checkout", fallback = FallbackStrategy.REQUIRED)
@SuppressWarnings("flagzen:cross-module-variants")
public interface Checkout {
    enum Variant { CLASSIC, EXPRESS }

    String pay(int cents);
}
```

To declare every feature of a compilation at once, pass the processor option instead:

```gradle
tasks.withType<JavaCompile> {
    options.compilerArgs.add("-Aflagzen.crossModuleVariants=on")
}
```

The missing values then produce a compile warning, not an error. At startup, FlagZen
refuses the application when a declared value still has no variant and no default.

## Limits

- **No `when` or `order` across modules.** A condition-ordered feature compiles its
  variants into its proxy, so its variants must live in its own module. A contributed
  variant cannot declare `when` or `order`. A contributed `@DefaultVariant` is allowed.
- **Boolean features keep their compile-time check.** A `REQUIRED` boolean feature needs
  both variants, or a default, in its own module.
- **Keep the service files when you repackage.** Shading and fat-jar tools can drop
  `META-INF/services/com.flagzen.spi.VariantContribution`. A variant that the feature's
  package cannot see then disappears, and its flag value no longer matches.

## Startup refusals

FlagZen checks the merged catalog before it creates any proxy. Each problem below stops
startup with one `FlagZenException`. The exception lists every case of that problem,
sorted, so its text does not depend on classpath order. A classpath with several kinds of
problem reports one kind per startup.

| Problem                                                               | Fix                                        |
| --------------------------------------------------------------------- | ------------------------------------------ |
| Two classes claim the same variant value                              | Remove one, or give it a different value   |
| A contributed value is not a constant of the feature's `Variant` enum | Add the constant, or correct the value     |
| Two classes claim the feature's default                               | Keep one `@DefaultVariant`                 |
| A variant targets a condition-ordered feature, or declares `order`    | Move the variant into the feature's module |
| The feature's module was compiled by FlagZen before 2.0.0             | Recompile that module with 2.0.0 or later  |
| A cross-module `REQUIRED` feature still has an unimplemented value    | Add the variant, or a `@DefaultVariant`    |

A feature that is not `REQUIRED` and lacks a variant for a declared value is not refused.
Startup logs one warning for it instead. See
[Startup Refusals](../reference/feature-dispatcher.md#startup-refusals) for the exact
messages.

## Result

The feature dispatches to variants from every module on the classpath. Conflicts stop the
application at startup instead of at the first dispatch.

## See Also

- [`@Variant` reference: cross-module rules](../reference/annotations.md#condition-and-order-are-same-module-only-200)
- [Cross-module declaration](../reference/annotations.md#cross-module-variants)
- [Startup completeness report](../reference/feature-dispatcher.md#startup-completeness-report)
- [Extend a typed feature from another module](typed-dispatch.md#5-extend-a-typed-feature-from-another-module)
