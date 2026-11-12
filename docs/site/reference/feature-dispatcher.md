# FeatureDispatcher Reference

Resolves feature interfaces to their active variant proxy implementations.

## Interface

```java
public interface FeatureDispatcher {
    <T> T resolve(Class<T> featureType);
    <T> T resolve(Class<T> featureType, EvaluationContext context);
}
```

## Methods

### `resolve(Class<T> featureType)`

Resolves a feature interface to a dispatch proxy implementing that interface.

**Signature**

```java
<T> T resolve(Class<T> featureType)
```

**Type Parameter**

- `T`: The feature interface type to resolve. Must be annotated with `@Feature`.

**Parameters**

- `featureType` (`Class<T>`): The feature interface class. Non-null.

**Returns**

- A proxy object that implements `T` and dispatches method calls to the active variant based on the current flag value.

**Behavior**

- The proxy is created once per feature per dispatcher and cached as a singleton
- Each method call on the proxy re-evaluates the flag value (dynamic dispatch)
- The flag value is retrieved from the configured `FlagProvider`
- If no variant matches, behavior is determined by the feature's `FallbackStrategy`

**Exceptions**

- `NullPointerException`: if `featureType` is null
- `UnmatchedVariantException`: if no variant matches and `fallback = FallbackStrategy.EXCEPTION`

**Example**

```java
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider));

// First call: proxy created and cached
CheckoutFlow flow1 = dispatcher.resolve(CheckoutFlow.class);

// Second call: cached proxy returned
CheckoutFlow flow2 = dispatcher.resolve(CheckoutFlow.class);

// Same object
assert flow1 == flow2;

// On each method call, the flag is re-evaluated
String result = flow1.execute(); // reads checkout-flow flag, calls active variant
```

### `resolve(Class<T> featureType, EvaluationContext context)`

Resolves a feature interface to a dispatch proxy bound to a provided evaluation context.

**Signature**

```java
<T> T resolve(Class<T> featureType, EvaluationContext context)
```

**Type Parameters**

- `T`: The feature interface type to resolve. Must be annotated with `@Feature`.

**Parameters**

- `featureType` (`Class<T>`): The feature interface class. Non-null.
- `context` (EvaluationContext): The evaluation context bound to the proxy. `null` means "no bound context".

**Returns**

- A new proxy bound to `context`. With a `null` context, the cached proxy that `resolve(Class<T>)` returns.

**Behavior**

- Every call on the returned proxy passes `context` to the flag provider via `FlagProvider.getString(key, context)` and the typed equivalents, on any thread
- The bound context beats every other source: context accessors, the scoped `FlagContext` and the default context are not consulted
- Each call returns a new proxy, so proxies bound to different contexts coexist; the proxy is not cached
- Each method call re-evaluates the flag
- `resolve` never writes `FlagContext` (changed in 2.0.0; see the [upgrade guide](../how-to/upgrade-to-2.md))

**Example**

```java
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider));

EvaluationContext context = EvaluationContext.builder()
    .targetingKey("user-7291")
    .attribute("plan", "enterprise")
    .build();

CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class, context);

// On each call, the context is passed to the flag provider
String result = flow.execute(); // provider can make targeted decision based on user-7291 / enterprise plan
```

## Creating a FeatureDispatcher

### Factory Methods

**`FlagZen.dispatcher(Consumer<FlagZenConfiguration> configurer)`**

Creates a dispatcher with an explicit flag provider. This is the only way to create a dispatcher.

```java
FlagProvider provider = new InMemoryFlagProvider();
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
```

FlagZen does not discover a `FlagProvider` on its own. You always pass one with `provider(...)`. If the configuration sets no provider, `FlagZen.dispatcher` throws `FlagZenException` ("No FlagProvider configured. Call provider() on FlagZenConfiguration."). Generated `FeatureMetadata` is the only thing discovered via `ServiceLoader`.

### Hooks and Failure Handling (v2.0.0)

**`FlagZen.dispatcher(Consumer<FlagZenConfiguration> configurer)`**

Creates a dispatcher from a configuration lambda. Besides the provider, the configuration registers dispatch hooks and a hook-failure handler.

| Method | Description |
| --- | --- |
| `provider(FlagProvider)` | Sets the flag provider. Required |
| `hook(DispatchHook)` | Registers a hook. Throws `NullPointerException` for `null`. May be called repeatedly |
| `hookFailureHandler(HookFailureHandler)` | Replaces the default failure handler. Throws `NullPointerException` for `null` |

```java
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c
        .provider(provider)
        .hook(first)
        .hook(second)
        .hookFailureHandler((hook, event, failure) -> failures.add(failure)));
```

**Hook SPI types** (package `com.flagzen.spi`, module `flagzen-core`):

| Type | Description |
| --- | --- |
| `DispatchHook` | Functional interface: `void onDispatch(DispatchEvent event)` |
| `DispatchEvent` | Record: `featureKey`, `outcome`, `variantValue` (non-null only for `RESOLVED`; the matched variant's canonical declared value, or its fully qualified class name if it declares none; bounded by the declared variants), `rawFlagValue` (nullable, unbounded cardinality) |
| `DispatchOutcome` | Enum: `RESOLVED`, `DEFAULT_VARIANT`, `NOOP_FALLBACK`, `UNMATCHED_VALUE`, `FLAG_MISSING`. May gain constants in minor releases |
| `HookFailureHandler` | Functional interface: `void onHookFailure(DispatchHook hook, DispatchEvent event, Throwable failure)` |

**Delivery contract**:

- One event per proxy method call, delivered to every registered hook in registration order
- Synchronous, on the dispatching thread. The hook set is fixed once the dispatcher is built
- Hooks observe only. They cannot change the served variant
- A throwing hook never alters dispatch. The failure goes to the `HookFailureHandler`, and the remaining hooks still receive the event
- The default handler logs at `WARNING` through `System.Logger` named `com.flagzen.hooks`
- A throwing handler is swallowed. A `VirtualMachineError` from a hook or a handler propagates to the caller
- A hook may dispatch a feature itself. A dispatch through the same dispatcher, made on the same thread while its hooks are being notified, is served normally but emits no event, so a hook never sees its own dispatches and cannot recurse. A dispatch through a different dispatcher still notifies that dispatcher's hooks

See [How to Observe and Analyze Flag Usage with Hooks](../how-to/hooks.md) and [`flagzen-hooks`](modules.md#flagzen-hooks) for ready-made statistics consumers.

### Context Accessors and the Default Context

The configuration also registers the ambient context sources that cached proxies consult on every call (see [Context Resolution Order](#context-resolution-order)).

| Method | Description |
| --- | --- |
| `contextAccessor(ContextAccessor)` | Registers a context accessor. Throws `NullPointerException` for `null`. May be called repeatedly |
| `defaultContext(EvaluationContext)` | Sets the default context, the last resort. Throws `NullPointerException` for `null`. A later call replaces an earlier one |

```java
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c
        .provider(provider)
        .contextAccessor(requestContextAccessor)
        .defaultContext(EvaluationContext.builder()
                .attribute("region", "eu-west")
                .build()));
```

Accessors are consulted by ascending `priority()`. Accessors of equal priority keep their registration order.

**Accessor failure policy**: a misbehaving accessor is a programmer error, and the feature call surfaces it:

- An exception that `getContext()` throws propagates unchanged out of the feature method call. No lower-precedence context is tried
- A `getContext()` that returns `null` instead of `Optional.empty()` fails the call with a `NullPointerException` that names the accessor class

An accessor that can run outside its source's scope (for example, off a request thread) returns `Optional.empty()` there.

### Startup Completeness Report

Constructing a dispatcher assembles the feature catalog: the generated metadata on the
classpath plus the variants other modules contribute to it. While it does so, FlagZen
checks every feature whose metadata reports its declared variant values against the
assembled variant map, and logs **one `WARNING` per incomplete feature** through
`System.Logger("com.flagzen")`:

```text
WHAT: flag 'cross-module-checkout' (feature com.example.CrossModuleCheckout) declares the
variant value(s) CLASSIC, PREMIUM, which no module on this classpath implements;
implemented: STREAMLINED.
WHY: ...
HOW: write a @Variant in any module for each value listed above, or give the feature a
@DefaultVariant to answer for them, or remove the value from the Variant enum when nothing
is meant to serve it.
```

Both lists are in the order the feature's `Variant` enum declares them, and together they
account for every declared value.

The report is **additive**, with one exception. Startup is not refused, the variant map
is unchanged, and a reported value still dispatches exactly as the feature's fallback
strategy says — an `UnmatchedVariantException` when that value is active. It exists so the
gap is visible at startup rather than at the first dispatch that selects it, which matters
once a feature's variants may be compiled in another module.

The exception: a `REQUIRED` feature that has
[declared itself cross-module](annotations.md#cross-module-variants) promised that every
declared value is served, and its own build could no longer check that. Such a feature
with no default is **refused** with `FlagZenException` instead of reported, in the same
words. Several such features are reported in one refusal, sorted by feature type.

The check reads each reported feature's own variant map when the catalog is built.
Generated metadata answers with a constant map, so this is exact for it; hand-written
metadata that fills its map in later can be reported, or refused, on the incomplete map.

A feature is **skipped without a record** when:

- its metadata reports no declared variant values — metadata generated by FlagZen
  &lt;= 1.1.x, or hand-written metadata. The runtime does not know what such a feature
  declares, so it asserts nothing about it; or
- it has a `@DefaultVariant`, its own or contributed from another module, which answers
  for any value no variant claims. This mirrors the compile-time coverage check, which is
  silent for the same reason.

The report is emitted once per catalog build and is not deduplicated across the process,
so an application that constructs two dispatchers — Spring registering proxies and then
building a dispatcher, for instance — sees it twice. The same holds for every refusal below:
each catalog build evaluates all of them, and in a Spring application the first one is
met while proxy bean definitions are registered, so it surfaces as a context startup
failure. Visibility depends on the host's
logging configuration: a configuration that routes `com.flagzen` below `WARNING`
suppresses it, as it does FlagZen's other startup warnings.

### Startup Refusals

Building the catalog refuses a classpath that cannot dispatch correctly, before any proxy
exists. Each refusal is one `FlagZenException` that lists every problem of its kind,
sorted, so its text does not depend on classpath order:

| Refused when                                                                    |
| ------------------------------------------------------------------------------- |
| Two differently named `FeatureMetadata` classes describe one feature            |
| A contribution targets a feature compiled by an older FlagZen (see below)       |
| A contribution targets a condition-ordered feature, or declares its own order   |
| A contributed key is not the canonical form of the feature's value type         |
| Two classes claim one variant value of a feature                                |
| A contributed value is not in the feature's `Variant` enum, or is null          |
| More than one class claims a feature's default                                  |
| A `REQUIRED` feature declared cross-module still has an unimplemented value     |

### Startup Refusal: a Contributed Variant Whose Target Module Is Too Old

**Any module whose `@Feature` a variant in another module contributes to must be compiled
with FlagZen 2.0.0 or later.** This is the one requirement to check before you move a
variant across a module boundary: the feature's module, not only the contributing one.

Metadata generated before 2.0.0 cannot report its declared variant values, its value type,
or whether it dispatches by condition order — the facts every cross-module check reads.
Constructing a dispatcher over such a target plus a contribution aimed at it therefore
throws `FlagZenException` instead of merging:

```text
WHAT: 1 variant(s) contributed from another module target a feature whose own module was
compiled by an older FlagZen:
  1. com.example.LegacyCheckout (flag 'legacy-checkout') <- impl.StreamlinedLegacyCheckout,
     value(s) STREAMLINED: the target's metadata reports version 2, below version 3
WHY: ...
HOW: recompile the module owning each feature listed above with FlagZen 2.0.0 or later ...
```

The refusal is raised while the catalog is assembled, before any proxy exists, so the
application is never handed a dispatcher built on a contribution nothing could check.
Every stale target on the classpath is reported in **one** numbered refusal, sorted by
feature then contributing class, so a half-finished upgrade is one piece of work rather
than one restart per module — and the text is byte-identical whatever order the classpath
is read in.

The check is evaluated **per contribution, never per feature**. A feature compiled by an
older FlagZen that no other module contributes to keeps dispatching its own variants
exactly as it did; nothing about upgrading FlagZen itself requires recompiling it.

Hand-written `FeatureMetadata` states its own `metadataVersion()`. If it claims 3 without
implementing the version-3 methods, contributions to it are admitted and the cross-module
checks silently read empty answers — keeping that number truthful is the author's
obligation.

### Variant Contribution SPI (2.0.0)

The annotation processor implements these interfaces for you: one
`VariantContribution` per `@Variant` class and feature, and one
`DefaultVariantContribution` per `@DefaultVariant` class and feature. Each is generated in
the variant's own package and registered in `META-INF/services`. Write one by hand only
when a variant cannot go through the processor.

`VariantContribution<T>` (`com.flagzen.spi`):

| Method                          | Returns                                                                                    |
| ------------------------------- | ------------------------------------------------------------------------------------------ |
| `featureType()`                 | The feature interface the variant serves                                                   |
| `contributingClassName()`       | The variant class's fully qualified name; refusals name it                                 |
| `variantSuppliers()`            | One supplier per variant value, keyed by the value's canonical form                        |
| `featureVisibleAtCompileTime()` | `true` when the feature was compiled in the same processor round as the variant            |
| `declaresConditionOrOrder()`    | `true` when the variant declares `when` or `order`; startup refuses it from another module |

`DefaultVariantContribution<T>` has `featureType()`, `contributingClassName()` and
`supplier()`. A feature admits at most one default class across the classpath.

For a typed feature, build each `variantSuppliers()` key with `com.flagzen.spi.VariantKey`:
`ofInt`, `ofLong`, `ofDouble`, `ofBoolean` or `ofString`. Startup refuses a key that is not
canonical, such as `"01"` for an `INT` feature or `"yes"` for a `BOOLEAN` one.

Startup reads both interfaces once, while it builds the catalog. The dispatch path never
reads them. See [How to Implement a Feature's Variants in Another
Module](../how-to/cross-module-variants.md).

## Proxy Behavior

### Dynamic Dispatch on Every Method Call

Each method call on the proxy evaluates the flag value at that moment:

```java
@Feature("checkout-flow")
public interface CheckoutFlow {
    String execute();
}

@Variant(value = "CLASSIC", of = CheckoutFlow.class)
public class ClassicCheckout implements CheckoutFlow {
    public String execute() { return "classic"; }
}

@Variant(value = "PREMIUM", of = CheckoutFlow.class)
public class PremiumCheckout implements CheckoutFlow {
    public String execute() { return "premium"; }
}

FlagProvider provider = new InMemoryFlagProvider();
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class);

provider.set("checkout-flow", "CLASSIC");
String result1 = flow.execute(); // "classic"

provider.set("checkout-flow", "PREMIUM");
String result2 = flow.execute(); // "premium" (no restart needed)
```

### Singleton Caching Per Feature Per Dispatcher

The same proxy object is returned for multiple calls to `resolve(Class<T>)`:

```java
CheckoutFlow flow1 = dispatcher.resolve(CheckoutFlow.class);
CheckoutFlow flow2 = dispatcher.resolve(CheckoutFlow.class);
assert flow1 == flow2; // true
```

This is safe because the proxy is stateless -- dispatch behavior depends only on the current flag value and the context in force at call time, not on proxy state. A proxy from `resolve(Class<T>, EvaluationContext)` with a non-null context is not cached: it carries its bound context.

### Context Resolution Order

The context is chosen on every method call, on the calling thread, in this fixed order (ADR-011):

1. **Bound** -- the context passed to `resolve(Class<T>, EvaluationContext)`. If present, nothing else is consulted.
2. **Accessor** -- the `ContextAccessor` instances the dispatcher was built with, sorted by `priority()` (lower value = higher priority; equal priorities keep registration order). The first non-empty context wins.
3. **Scoped** -- the context set by `FlagContext.run(...)` on the calling thread.
4. **Default** -- the default context the dispatcher was built with.
5. **None** -- the flag provider gets a contextless lookup (`getString(key)` and the typed equivalents).

Because the chain runs at call time, a proxy resolved once (for example a Spring singleton) still sees each request's accessor and scoped context. `resolve()` never writes `FlagContext`.

A bound context applies only to its own proxy. A feature that a variant calls internally resolves its context from step 2 onward; scope it with `FlagContext.run(...)` to target both.

Register accessors and the default context with `contextAccessor(...)` and `defaultContext(...)` on the configuration (see [Context Accessors and the Default Context](#context-accessors-and-the-default-context)). In Spring Boot, `ContextAccessor` and `EvaluationContext` beans do the same (see [Spring Auto-Configuration](spring-auto-configuration.md)).

## Fallback Strategies

The `FallbackStrategy` enum on `@Feature` determines what happens when no variant matches:

|       Strategy        |                                   Behavior                                   |
| --------------------- | ---------------------------------------------------------------------------- |
| `EXCEPTION` (default) | Throw `UnmatchedVariantException`                                            |
| `REQUIRED`            | Throw `UnmatchedVariantException`; the build checks every value is covered   |
| `NOOP`                | Return default value (null for objects, 0 for primitives, false for boolean) |

The proxy is not aware of the strategy -- the generated proxy code handles it.

## Thread Safety

- `FeatureDispatcher` is thread-safe
- Proxies are immutable after creation and are thread-safe
- Multiple threads can concurrently call `resolve()` and invoke methods on proxies
- Context never crosses threads: each call uses the bound context, or the accessor, scoped and default context of the calling thread
- Flag values can change between calls (proxies re-evaluate on each call)

## Exception Handling

### `UnmatchedVariantException`

Thrown when:

- No variant matches the flag value
- No `@DefaultVariant` is defined
- Feature's `fallback = FallbackStrategy.EXCEPTION`

Example:

```java
@Feature("checkout-flow")
public interface CheckoutFlow {
    String execute();
}

@Variant(value = "CLASSIC", of = CheckoutFlow.class)
public class ClassicCheckout implements CheckoutFlow {
    public String execute() { return "classic"; }
}

FlagProvider provider = new InMemoryFlagProvider();
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class);

provider.set("checkout-flow", "UNKNOWN");
flow.execute(); // throws UnmatchedVariantException
```

### `FlagZenException`

Thrown by `FlagZen.dispatcher(...)` when the configuration sets no `FlagProvider`.

## Integration

### Spring Boot

Spring Boot auto-configuration (`flagzen-spring`) registers a `FeatureDispatcher` bean:

```java
@Service
public class OrderService {
    @Autowired
    private CheckoutFlow checkoutFlow;
    // dispatcher resolved automatically
}
```

### JUnit 5

The testing extension (`flagzen-test`) provides a test-scoped dispatcher:

```java
@ExtendWith(FlagZenExtension.class)
class CheckoutTest {
    @Test
    @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
    void testClassicFlow(CheckoutFlow flow) {
        assertEquals("classic", flow.execute());
    }
}
```

## Best Practices

- **Create one dispatcher per application**: Reuse the same `FeatureDispatcher` instance across your application. Proxies are cached, so subsequent calls are cheap.
- **Do not cache proxies separately**: The dispatcher caches proxies for you. Do not create and store your own proxy references.
- **Pass context for targeted decisions**: If your flag provider supports user/segment targeting, pass an `EvaluationContext` to `resolve(Class, EvaluationContext)`.
- **Plan for missing flags**: Use `@DefaultVariant` or `FallbackStrategy.NOOP` for optional features to gracefully degrade when flags are absent.

## Related

- `@Feature` — marks feature interfaces
- `@Variant` — marks variant implementations
- `FlagProvider` — pluggable flag value source
- `EvaluationContext` — context for targeted resolution
- `ContextAccessor` — ambient context source SPI
- `DispatchHook` — dispatch observation SPI ([how-to](../how-to/hooks.md))
