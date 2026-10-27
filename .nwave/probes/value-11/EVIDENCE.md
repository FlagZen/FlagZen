# Value 11 design probes — package-private @Variant in another package of the feature's own module

Host: darwin 27.0.0, Temurin 25.0.1. Classpath: flagzen-core-1.2.0-SNAPSHOT.jar + javapoet-1.13.0.jar.
Sources: src/com/probe/api/ProbeCheckout.java (@Feature "probe-checkout"),
src/com/probe/impl/HiddenCheckout.java (package-private @Variant "HIDDEN", different package, same module).

## Probe 1 — does today's processor make this case compile? (NO)

    javac -cp CP -processorpath CP -d out -s gen $(find src -name '*.java')

exit 1; stderr (probe-stderr.txt):

    gen/com/probe/api/ProbeCheckout_FlagZenMetadata.java:7: error: HiddenCheckout is not public in com.probe.impl; cannot be accessed from outside package
    import com.probe.impl.HiddenCheckout;

Facts measured, not inferred:
- The ONLY generated reference to the variant class is `MetadataGenerator.buildVariantSuppliersMethod`
  output (`"HIDDEN", (Supplier<ProbeCheckout>) HiddenCheckout::new`).
- The generated map-based proxy `ProbeCheckout_FlagZenProxy` contains NO reference to the
  variant class (grep: no match) — it receives the variants map as a constructor parameter.
- `variantClassNames()` carries the name as a String literal, so it is accessibility-neutral.
- The contribution `com.probe.impl.HiddenCheckout_ProbeCheckout_FlagZenContribution` IS generated
  in the variant's own package even in this failing compilation.

## Probe 2 — does the post-fix artifact shape compile and dispatch? (YES)

Built the shape the fix produces, without writing the fix: compiled the feature alone (no variant
in the round => `variantSuppliers()` returns `Map.of()`), compiled the variant separately, then
merged both outputs into ONE module class output (moduleout/), carrying both service files.

    moduleout/META-INF/services/com.flagzen.spi.FeatureMetadata      -> com.probe.api.ProbeCheckout_FlagZenMetadata
    moduleout/META-INF/services/com.flagzen.spi.VariantContribution  -> com.probe.impl.HiddenCheckout_ProbeCheckout_FlagZenContribution
    generated metadata: public Map<String, Supplier<ProbeCheckout>> variantSuppliers() { return Map.of(); }

Run through the public port only (`FlagZen.dispatcher` + a FlagProvider), probe2-run.txt:

    DISPATCH_RESULT=HiddenCheckout
    VARIANT_IS_PUBLIC=false
    VARIANT_PACKAGE=com.probe.impl
    FEATURE_PACKAGE=com.probe.api
    SAME_CODE_SOURCE=true

Consequences carried into the design:
- Inhabitation + public reachability of the fixed design are measured, not argued.
- The three oracle discriminators (not public / different package / same code source) are
  constructible from the public runtime, so the oracle cannot be satisfied by making the
  fixture public or by moving it to another module.
- For an inaccessible variant the contribution is the SOLE route, so losing the
  VariantContribution service file (shading) loses that variant. This is ADR-031
  Alternative D's exposure, accepted only for variants the union cannot cover.
