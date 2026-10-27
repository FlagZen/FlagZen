# Probe evidence — value 8 (cross-module @DefaultVariant), 2026-10-27

Host: Temurin 25.0.1, javac 25.0.1, macOS (darwin 27.0.0).
Processorpath: `flagzen-core/build/libs/flagzen-core-1.2.0-SNAPSHOT.jar` + javapoet 1.13.0.
Artifacts: `xdef/` (sources, generated sources, compile logs).

1. A `@Feature(fallback = REQUIRED)` interface with NO nested `Variant` enum, NO local
   `@Variant` class and NO `@DefaultVariant` compiles with exit 0 and ZERO diagnostics
   (`xdef/api-compile.log` is empty). So the value-8 acceptance fixture shape needs no
   cross-module declaration and triggers no coverage error or unused-variant warning.

2. MEASURED GAP. A module containing ONLY a `@DefaultVariant(of = Fallbackable.class)`
   class, compiled against the feature's output with the FlagZen processor on the
   processorpath, generates NOTHING and emits NO diagnostic: exit 0, empty
   `xdef/impl-compile.log`, and `xdef/out/impl` holds only `ContributedDefault.class`.
   A cross-module default variant is silently dropped today. This is the gap value 8
   closes and the pre-craft RED of its oracle.

3. BEHAVIOUR-CHANGE BASIS. Two `@DefaultVariant` classes for ONE feature in the SAME
   compilation compile with exit 0 and no diagnostic, and the generated metadata silently
   bakes one of them. The pick is SOURCE-ORDER DEPENDENT: with `AlphaDefault` first,
   `defaultVariantSupplier()` returns `AlphaDefault::new` (`xdef/gen/dup/.../LocalFeature_FlagZenMetadata.java:36`);
   with `BetaDefault` first it returns `BetaDefault::new`
   (`xdef/gen/dup2/.../LocalFeature_FlagZenMetadata.java:36`). Cause:
   `FlagZenProcessor.findDefaultVariant` returns the first match of
   `roundEnv.getElementsAnnotatedWith(DefaultVariant.class)`, an unordered Set
   (`FlagZenProcessor.java:234-259`).

4. No compilation unit in this repository declares two `@DefaultVariant` classes for one
   feature: the three in-repo `@DefaultVariant(of = CheckoutFlow.class)` occurrences are in
   three separate compile-testing tests, one real annotation each. The value-8 refusal
   therefore cannot fire on existing repository code.

Read, not probed:
5. `MetadataGenerator.java:154` passes `defaultVariant` into the ORDERED proxy constructor
   `new OrderedProxy(flagProvider, defaultVariant, fallbackStrategy, notifier)`, so the
   default slot has no interaction with condition ordering.
6. `FeatureProxyRegistrar.java:36` and `FlagZenExtension.java:92` read metadata only to
   collect feature TYPES and delegate proxy construction to `FeatureDispatcher`;
   `DefaultFeatureDispatcher.java:167` is the only production consumer of
   `metadata.defaultVariantSupplier()`. One merged default therefore reaches all three ports.
