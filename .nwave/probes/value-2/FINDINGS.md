# Probe evidence — value 2 (package-private variant in the feature's own package), 2026-10-27

Artifacts: `pkgpriv/` (javac + runtime dispatch probe). Commands and raw output are in
`pkgpriv/compile.log`, `pkgpriv/dispatch-classic.log`, `pkgpriv/dispatch-streamlined.log`,
`pkgpriv/contrib-compile.log`, `pkgpriv/merge-dedupe-run.log`.

1. CONFIRMS the PO's unverified inference (brief.md:188) as a measured FACT. A PACKAGE-PRIVATE
   `@Variant` class in the feature's OWN package compiles today with exit 0 and ZERO diagnostics
   (`pkgpriv/compile.log` is empty), and the generated `Checkout_FlagZenMetadata.variantSuppliers()`
   contains `(Supplier<Checkout>) ClassicCheckout::new` for the package-private class
   (`pkgpriv/gen/com/example/pp/Checkout_FlagZenMetadata.java:30-33`).
2. Dispatch through the REAL public driving port works today:
   `FlagZen.dispatcher(c -> c.provider(p)).resolve(Checkout.class).run()` prints
   `DISPATCH RESULT: classic` for provider value CLASSIC and `streamlined` for STREAMLINED.
   The observation is therefore GREEN BEFORE CRAFT: value 2 is a lock, not a RED_TO_GREEN.
3. `VariantValidator` contains no visibility or modifier check on a variant class (read in full);
   nothing in the processor rejects or warns about a non-public variant.
4. The value-1 mechanism preserves it. A PUBLIC contribution class emitted in the
   package-private variant's own package -- which for this case is also the FEATURE's package --
   compiles a `ClassicCheckout::new` supplier behind a `Supplier<?>` return type with no
   visibility error (`pkgpriv/contrib-compile.log` empty, exit 0).
5. The union-with-name-equality merge is exercised by this case and dedupes: the feature's own
   metadata entry and the contribution carry the SAME contributing class name, so the merged map
   has exactly the own keys, 0 conflicts, and dispatch still returns `classic`
   (`pkgpriv/merge-dedupe-run.log`: `dedupe (name equality)` twice, `conflicts: 0`, `PROBE PASS`).
6. NOT measured by this probe: GraalVM native-image behaviour, and whether the Spring proxy bean
   and `@PinFlag` injection paths see the same merged map (they consume only `featureType()`,
   so this is an INFERENCE, not a measurement).
7. Documentation gap measured: `docs/site/reference/annotations.md` lists the `@Variant`
   constraints explicitly (including "Cannot be used on abstract classes or inner classes") and
   says NOTHING about class visibility, so the guarantee is currently neither documented nor
   tested. `grep -rn "package-private"` over all `*.java`, `*.md`, `*.feature` and `*.kts`
   outside `build/` returns no match.
