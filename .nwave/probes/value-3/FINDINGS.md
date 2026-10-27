# Probe evidence — value 3 (package-private variant in a DIFFERENT module from its @Feature), 2026-10-27

Artifacts: `xmodpp/` (four-compilation javac probe, real jars, real public driving port).
Raw output: `xmodpp/api-compile.log`, `xmodpp/impl-compile.log`, `xmodpp/merged-compile.log`,
`xmodpp/run-compile.log`, `xmodpp/dispatch-run.log`, `xmodpp/no-contribution-run.log`.

Shape: module A (`com.example.api3`) holds the `@Feature` and NO variant; module B
(`com.example.impl3`) holds a TOP-LEVEL PACKAGE-PRIVATE `@Variant` plus the hand-written
stand-in for the designed generated contribution; module D stands in for FeatureCatalog's
MERGED result and constructs the module-A generated proxy; module E is the caller. Each module
is packaged as a real `.jar` and the run uses `java -cp` over those jars.

1. A package-private `@Variant` in a module compiled against the feature's jar, together with a
   PUBLIC contribution class in that variant's own package, compiles with exit 0 and ZERO
   diagnostics (`impl-compile.log` is empty). The processor generates NOTHING in that module
   today -- `out/impl` holds only the two hand-written classes -- which reconfirms the value-1
   gap for the package-private case and shows no visibility check stands in the way.
2. END-TO-END THROUGH THE REAL PUBLIC DRIVING PORT, which no earlier probe measured:
   `FlagZen.dispatcher(c -> c.provider(p)).resolve(PpCheckout.class).execute()` returns
   `classic-xmod-pp`, the package-private class's own behaviour, exit 0
   (`dispatch-run.log`). No `IllegalAccessError`. The same run prints
   `variant is public: false`, `feature package: com.example.api3`,
   `variant package: com.example.impl3`, so the dispatched instance really is a non-public
   class in a foreign package. The call is a typed interface call on `PpCheckout`, no
   reflection on the dispatch path.
3. The jar boundary is crossed: all four modules are separate jars on one classpath and
   `same classloader: true`. Contribution and variant are co-located in ONE package inside ONE
   jar by construction, so they share a runtime package under any loader topology that keeps a
   jar's classes together; the access check that could fail never spans jars.
4. FALSIFIER MEASURED. With the contribution absent -- the feature's own generated metadata,
   whose `variantSuppliers()` is `Map.of()`, as the only metadata -- the same run exits 1 with
   `UnmatchedVariantException: No variant matches flag value 'CLASSIC' for key
   'xmod-pp-checkout'. Known variants: ` (`no-contribution-run.log`).
5. Compiling the feature alone emits one flagzen warning per declared-but-unimplemented enum
   value (`api-compile.log`: `PpCheckout.Variant.CLASSIC has no @Variant implementation`) and
   NO error, because the fixture keeps the default EXCEPTION fallback.
6. NOT measured: GraalVM native-image (not installed on this host); Spring's
   `FeatureProxyRegistrar` and `FlagZenExtension` paths with a package-private cross-module
   variant; and the REAL generated contribution, which value 1's craft owns -- the contribution
   class here is a hand-written stand-in of the shape value 1's design fixes.
