# Value 7 probe findings — typed cross-module dispatch (M11)

Observation under design: "Cross-module variants dispatch for int, long, boolean
and double features, not only string features."

All four findings below are MEASURED on this host (Temurin 25.0.1, repo worktree
at 7b0d09c). Logs in this directory.

## A. The typed parse downstream of the merge is where order-independence breaks

Probe: `TypedKeyAlgebra.java`, `BooleanCollision.java` ->
`probe-a-typed-key-algebra.log`.

`MetadataGenerator.buildTypedMapConversion` (MetadataGenerator.java:176) emits
`variants.forEach((k, v) -> integerVariants.put(Integer.parseInt(k), v))` inside
`createProxy`. Measured consequences for a map keyed by arbitrary strings:

- `Integer.parseInt` / `Long.parseLong` / `Double.parseDouble` THROW
  `NumberFormatException` on an unparseable key, from inside generated code,
  during proxy construction.
- `Boolean.parseBoolean` does NOT throw. It is total and silently coercing:
  `"yes"`, `"1"`, `"banana"`, `""` all become `false`.
- Distinct string keys collapse after parsing. `{"1","01","+1"}` -> ONE typed
  entry `{1=PlusOneVariant}`: two variants silently lost.
- The surviving entry depends on map iteration order. `{"false","yes"}` yields
  `{false=YesVariant}`; the same two keys inserted in the other order yield
  `{false=FalseVariant}`. No diagnostic either way.

The shared design's order-independence obligation holds over the STRING-keyed
merge, but the typed parse downstream of it reintroduces an order-dependent
silent winner. This is reachable only for a typed feature, so it is this value's
own boundary, not value 1's or value 4's.

- `String.valueOf(double)` round-trips EXACTLY through `Double.parseDouble` for
  0.0, -0.0, 1.0, 0.5, 1e-3, 1e21, 1/3, MIN_VALUE, MAX_VALUE, NaN, Infinity.
  So the canonical form emitted by `VariantModel.variantKeyLiteral` is never
  itself the cause of a DOUBLE mismatch.
- The predicate `String.valueOf(parse(k)).equals(k)` ACCEPTS every canonical
  key and REFUSES `"01"`, `"+1"`, `" 1"`, `"PREMIUM"`, `"9L"`, `"TRUE"`,
  `"yes"`, `""`, `"1e2"`, `".5"`, `"0.50"`. One rule closes the
  NumberFormatException, the boolean silent coercion and the post-parse
  collision together.

## B. @Feature(type=) IS readable off a precompiled classpath element

Probe: `xmodtyped/`, `probe-b-feature-annotation-readable.log`.

A throwaway processor on the CONTRIBUTING module's processorpath, compiling only
`probe.impl.TwoIsStreamlined` against a precompiled `probe.api.TypedCheckout`:

```
[PROBE-B] variant element = probe.impl.TwoIsStreamlined  intValue.length=1  value.length=0
[PROBE-B] target element = probe.api.TypedCheckout  kind=INTERFACE  fromSourceRound=false
[PROBE-B] MEASURED: @Feature readable from classpath element: value=typed-checkout type=INT fallback=EXCEPTION
```

`@Feature` is `RetentionPolicy.CLASS`, and `javax.lang.model` reads it from a
classpath `TypeElement` the round never saw as source. The contributing module
therefore knows the target's declared value type at compile time with NO
`GeneratedFeatureDescriptor` and no new annotation, so the canonical key form is
decidable in the variant's own compilation and the existing
`VariantValidator.hasTypeMismatch` becomes reachable cross-module unchanged.

## C. The typed feature's own module compiles green with zero variants, and the
   contributing module still generates nothing

Probe: `out-api-real/`, `gen-src/`, `out-impl-real/`.

`@Feature(value="typed-checkout", type=INT)` with ZERO `@Variant` in its own
compilation, real `FlagZenProcessor`: exit 0, generating
`TypedCheckout_FlagZenMetadata` and `TypedCheckout_FlagZenProxy`. The generated
metadata reads verbatim:

```java
public Map<String, Supplier<TypedCheckout>> variantSuppliers() { return Map.of(); }
...
Map<Integer, Supplier<TypedCheckout>> integerVariants = new HashMap<>();
variants.forEach((k, v) -> integerVariants.put(Integer.parseInt(k), v));
return new TypedCheckout_FlagZenProxy(flagProvider, integerVariants, defaultVariant, FallbackStrategy.EXCEPTION, notifier);
```

So a merged String-keyed map handed to the unchanged 4-arg `createProxy` IS
converted to the typed map with no new conversion code, exactly as the shared
design claims. Confirmed by reading the generated source, not by inference.

Compiling the variant-only module with the real processor produced exactly one
file, `out-impl-real/probe/impl/TwoIsStreamlined.class`: no contribution, no
service file. Value 1's measured gap re-confirmed for a TYPED feature.

## D. A pre-existing contradiction in docs/site/how-to/typed-dispatch.md

`FeatureModel.hasOrderedDispatch()` (FeatureModel.java:43) is true ONLY when a
variant declares an explicit `order()`. A plain
`@Variant(doubleValue = @CloseTo(...))` therefore gets the MAP-based proxy,
whose `buildMapBasedDoubleResolveMethod` does `variants.get(rawValue)` — an
exact `Double.equals` match. The `delta` is honoured only by
`buildOrderedDoubleResolveMethod` (ProxyGenerator.java:398).

`docs/site/how-to/typed-dispatch.md:56-79` states the opposite: it declares
`provider.set("discount-rate", "0.14")` dispatches to a `@CloseTo(0.15, ...)`
variant that declares no `order`. The same block also names the attribute
`tolerance`, while `CloseTo` declares `delta()` (CloseTo.java:18).

Whether the CODE (silently dropping the declared delta on the map path) or the
DOC is wrong is a product decision outside this slice. This value documents the
measured map-path semantics and corrects the two contradicted claims on the page
it must edit anyway; it changes no dispatch semantics and reports the underlying
code/doc contradiction to its owner.

## Baseline

`./gradlew :flagzen-core:test --tests TypedDispatchGenerationTest --tests
TypedVariantCompilationTest --tests DefaultFeatureDispatcherTest` -> BUILD
SUCCESSFUL. The prefactoring's preserved observation has a trustworthy green
oracle.

## E. The runtime cannot read @Feature, so valueType() must be an SPI member

Probe: `RuntimeRetentionCheck.java` -> `probe-d-runtime-retention.log`.

```
Class.forName(probe.api.TypedCheckout).getAnnotations() = []
getAnnotation(com.flagzen.Feature) = null
```

`@Feature` is `RetentionPolicy.CLASS` (Feature.java:11), so javac sees it off a
classpath element (finding B) but `java.lang.reflect` does NOT. The declared
value type therefore reaches the runtime only through a generated
`FeatureMetadata` member. This is why the canonical-key guard needs
`valueType()` added to the SPI rather than a reflective lookup, and it is also a
second confirmation that the dispatch path stays reflection-free.
