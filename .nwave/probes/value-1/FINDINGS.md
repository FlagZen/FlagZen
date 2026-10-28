# Probe evidence — value 1 (cross-module dispatch), 2026-10-27

Artifacts: `baseline-acceptance.log`, `rerun-acceptance.log`, `cleantest-acceptance.log`,
`xmod/` (two-compilation javac probe + runtime merge probe).

1. Baseline `./gradlew :flagzen-acceptance-tests:test --console=plain` exits 0, 291 PASSED lines.
2. A repeated run is UP-TO-DATE and prints 0 PASSED lines -> the observation is unreadable
   without forcing a re-run. `:flagzen-acceptance-tests:cleanTest :flagzen-acceptance-tests:test`
   exits 0 and prints the scenario names again (`cleantest-acceptance.log:617`).
3. A @Feature interface with a declared `Variant` enum and ZERO @Variant classes in its own
   compilation COMPILES (3 flagzen warnings, no error) and generates metadata whose
   `variantSuppliers()` is `Map.of()` and whose `metadataVersion()` is 2.
4. A module containing only a @Variant class, compiled against the feature jar with the FlagZen
   processor on the processorpath, generates NOTHING today (`xmod/out/impl` holds only the
   variant class). This is the measured gap value 1 closes.
5. A public contribution class emitted in the VARIANT's own package compiles a
   `StreamlinedCheckout::new` supplier for a PACKAGE-PRIVATE variant class.
6. Discovering that contribution through `ServiceLoader` from a separate classpath root,
   merging it into the feature's empty supplier map and calling the unchanged
   `metadata.createProxy(...)` dispatches to the other module's variant: `DISPATCH RESULT: streamlined`.
7. Without the contribution on the classpath the same run throws
   `UnmatchedVariantException: No variant matches flag value 'STREAMLINED' for key 'checkout-flow'.
   Known variants: ` -- the measured pre-craft RED and the oracle's falsifier.
8. `FeatureProxyRegistrar.deriveBeanName` keys on `Class.getSimpleName()` and `registerProxy`
   SILENTLY SKIPS an already-registered bean name. `SpringAutoConfigurationTest:65` asserts
   `hasBean("checkoutFlow")` for `com.flagzen.acceptance.fixtures.CheckoutFlow`, so a
   cross-module fixture interface also named `CheckoutFlow` would collide on that bean name in a
   classpath-order-dependent way. The value-1 fixture must carry a distinct simple name.
