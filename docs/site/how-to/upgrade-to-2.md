# How to Upgrade from 1.x to 2.0

Move an application from FlagZen 1.x to 2.0.

## Goal

Compile and start an application on FlagZen 2.0.0. Most applications need only the
version change and a full rebuild. The source changes below apply only to code that
uses the affected attributes or relies on `resolve()` setting the thread context.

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

### 6. Stop relying on `resolve(type, context)` to set the thread context

In 1.x, `resolve(type, context)` wrote `context` into `FlagContext` and left it there.
In 2.0, it returns a proxy bound to `context` and never touches `FlagContext`. The 1.x
behaviour leaked one user's context into later calls and other requests.

Code that used the side effect must scope the context explicitly:

```java
// 1.x: the context also leaked into checkout, payment and FlagContext.current()
dispatcher.resolve(PricingTier.class, context);
checkout.execute();

// 2.0: scope the context to the block
FlagContext.run(context, () -> checkout.execute());

// 2.0: or bind it to the proxy you call
dispatcher.resolve(CheckoutFlow.class, context).execute();
```

Also check these 1.x patterns:

- `resolve(type, null)` cleared `FlagContext`. It now behaves like `resolve(type)`.
  Scope contexts with `FlagContext.run` instead of setting and clearing them.
- Two `resolve(type, ...)` calls with different contexts returned the same proxy. They
  now return two proxies. Do not compare them with `==`.
- Context accessors and the default context applied only on the thread that called
  `resolve()`. They now apply on every call, on the calling thread.
- `FlagContext.set` and `FlagContext.clear` are deprecated for removal in 3.0.0. They
  still work. Replace each `set` and `clear` pair with `FlagContext.run(context, ...)`,
  which restores the previous context when the block exits.

### 7. Check OpenFeature flags that resolve with reason `DEFAULT`

`flagzen-openfeature` now treats an evaluation with reason `DEFAULT` as a served value.
In 1.x it was absent, so FlagZen applied the feature's fallback. A provider such as flagd
reports `DEFAULT` when it serves the flag's configured default variant, and FlagZen now
dispatches on that value.

If a feature relied on `DEFAULT` to reach its `@DefaultVariant` or fallback strategy, make
the provider return an error for that flag instead, for example by removing the flag. See
[Connect to OpenFeature](openfeature.md).

## Result

The application compiles and starts on 2.0.0 and can use hooks, condition predicates and
variants from other modules.

## See Also

- [Changelog](https://github.com/FlagZen/FlagZen/blob/main/CHANGELOG.md)
- [Observe Flag Usage with Hooks](hooks.md)
- [Use Condition Predicates](conditions.md)
- [Implement Variants in Another Module](cross-module-variants.md)
