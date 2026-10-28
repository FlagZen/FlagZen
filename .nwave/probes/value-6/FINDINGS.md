# Probe evidence — value 6 (condition-ordered cross-module refusal), 2026-10-27

Harness: two javac compilations plus one runtime merge probe, mirroring the value-1 probe shape.
Artifacts: `api-compile.log`, `impl-compile.log`, `run-compile.log`, `run-STREAMLINED.log`,
`run-CLASSIC.log`, generated sources under `gen/api/`.

Commands (from this directory; CORE=../../../flagzen-core/build/classes/java/main):

    javac -proc:full -processor com.flagzen.processor.FlagZenProcessor -cp "$CORE" \
      -processorpath "$CORE:$JAVAPOET" -s gen/api -d out/api $(find api -name '*.java')
    javac -proc:full -processor com.flagzen.processor.FlagZenProcessor -cp "$CORE:out/api" \
      -processorpath "$CORE:$JAVAPOET" -s gen/impl -d out/impl $(find impl -name '*.java')
    javac -proc:none -cp "$CORE:out/api:out/impl" -d out/run $(find gen/api run -name '*.java')
    java -cp "$CORE:out/api:out/impl:out/run" com.example.run.OrderedMergeProbe STREAMLINED|CLASSIC

1. MEASURED MECHANISM OF THE SILENT DROP. For the ordered feature `OrderedCheckout`
   (`@Variant(value="CLASSIC", of=OrderedCheckout.class, order=1)` in its own module), the
   generated `OrderedCheckout_FlagZenMetadata.createProxy(flagProvider, variants, defaultVariant,
   notifier)` DISCARDS its `variants` parameter entirely:
   `return new OrderedCheckout_FlagZenProxy(flagProvider, defaultVariant, FallbackStrategy.EXCEPTION, notifier);`
   (`gen/api/com/example/api/OrderedCheckout_FlagZenMetadata.java:49`). No merged map entry can
   reach a condition-ordered proxy, by construction.

2. MEASURED BEHAVIOUR OF THE SILENT DROP (`run-STREAMLINED.log`). Handing a merged map
   `[CLASSIC, STREAMLINED]` to that `createProxy` constructs the proxy with NO diagnostic and then
   fails dispatch with:
   `com.flagzen.UnmatchedVariantException: No variant matches flag value 'STREAMLINED' for key
   'ordered-checkout'. Predicates evaluated: []`
   The contributing class is named nowhere, the limitation is named nowhere, and the message's
   "Predicates evaluated: []" actively misdirects. This is the pre-craft RED and the oracle's
   falsifier wording. With `CLASSIC` the same proxy returns `classic` (`run-CLASSIC.log`), so the
   baked path is unaffected.

3. NO ORDERED-NESS SIGNAL EXISTS TODAY. `FeatureMetadata` public members measured at runtime:
   `[createProxy, createProxy, defaultVariantSupplier, fallbackStrategy, featureType, flagKey,
   metadataVersion, variantSuppliers]`. The catalog therefore cannot decide anything about
   ordered-ness until `orderedDispatch()` is added; this is not an inference from the source.

4. THE CONTRIBUTOR-SIDE CASE IS REACHABLE AND TOTALLY SILENT (`impl-compile.log` is EMPTY,
   exit 0). A valued cross-module variant that declares its own dispatch order,
   `@Variant(value="STREAMLINED", of=OrderedCheckout.class, order=5)`, compiled in another module
   against the api classes with the processor on the processorpath, produces ZERO diagnostics and
   generates nothing today. Nothing warns the author that `order = 5` can never be honoured,
   because the contribution carrier is (value -> supplier) and carries neither order nor predicate.

5. REGRESSION GUARD IS REAL AND GREEN NOW. `./gradlew :flagzen-core:cleanTest :flagzen-core:test
   :flagzen-examples:cleanTest :flagzen-examples:test --console=plain` -> BUILD SUCCESSFUL,
   237 PASSED lines. It covers same-module ordered dispatch end-to-end through real generated
   metadata: `ConditionDispatchIntegrationTest` (STRING, `PricingTier`, order=1 exact + order=2
   predicate) and `ConditionPredicateExampleTest` (INT, `RetryStrategy`, `order = 1`). These are
   exactly the features a refusal that ignored same-round visibility would break at startup.

UNMEASURED (carried as uncertainty, not as fact): GraalVM native-image behaviour; how Spring Boot
renders a FlagZenException thrown from FeatureProxyRegistrar; behaviour when the target feature's
metadata was generated before this slice's generator (reports no ordered-ness) -- that residue is
owned by the shared pre-version-3 refusal, which is not in this value's dependency set.
