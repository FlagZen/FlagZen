# How to Upgrade from 1.x to 2.0

Move an application from FlagZen 1.x to 2.0.

## Goal

Compile and start an application on FlagZen 2.0.0. Most applications need only the
version change and a full rebuild. The two source changes below apply only to code that
uses the affected attributes.

## Steps

### 1. Change every FlagZen coordinate to 2.0.0

All modules release together. Use one version for all of them:

```gradle
dependencies {
    implementation("com.flagzen:flagzen-core:2.0.0")
    annotationProcessor("com.flagzen:flagzen-core:2.0.0")
}
```

### 2. Recompile every module that declares a `@Feature`

The 2.0.0 processor generates metadata version 3. A dispatcher still runs features
compiled by 1.x, with two limits:

- They emit no [dispatch hook](hooks.md) events. FlagZen logs one warning per such
  feature when hooks are registered.
- Startup refuses a variant from another module that targets such a feature. See
  [Implement Variants in Another Module](cross-module-variants.md).

A full rebuild removes both limits.

### 3. Write `booleanValue` as a boolean

`@Variant.booleanValue` is now `boolean[]`, not `String`:

```java
// 1.x
@Variant(booleanValue = "true", of = DarkMode.class)

// 2.0
@Variant(booleanValue = true, of = DarkMode.class)
```

The 1.x form read any text except `"true"` as `false`, so `"yes"` silently selected the
wrong branch. The compiler now rejects the old form. `@WhenTrue` and `@WhenFalse` are
unchanged.

### 4. Remove a `Variant` enum from a typed feature

A nested `Variant` enum on an `INT`, `LONG`, `DOUBLE` or `BOOLEAN` feature is now a
compile error. The enum names string values, which a typed flag value never equals.
Delete the enum. Declare the values in the variants' typed attributes (`intValue`,
`longValue`, `doubleValue`, `booleanValue`) instead.

### 5. Check startup for new refusals

2.0.0 refuses some classpaths at startup that 1.x accepted silently:

- Two differently named `FeatureMetadata` classes for one feature, for example two
  copies of a feature module on the classpath. 1.x used whichever came first.
- Two `@DefaultVariant` classes for one feature. 1.x picked one without a defined order.

Each refusal is a `FlagZenException` that names the classes involved. Remove the
duplicate.

## Result

The application compiles and starts on 2.0.0 and can use hooks, condition predicates and
variants from other modules.

## See Also

- [Changelog](https://github.com/FlagZen/FlagZen/blob/main/CHANGELOG.md)
- [Observe Flag Usage with Hooks](hooks.md)
- [Use Condition Predicates](conditions.md)
- [Implement Variants in Another Module](cross-module-variants.md)
