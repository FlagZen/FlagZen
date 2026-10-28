# Evolution: flagzen-cross-module

Date: 2026-10-28

## Purpose
    M11: let a @Variant or @DefaultVariant compiled in one module serve a @Feature published by another, and support package-private variant classes wherever they live, without runtime reflection on the dispatch path and without letting classpath order decide dispatch.

## Key decisions
-     Startup merge over the existing ServiceLoader seam; every variant announces itself through a contribution generated in its own package, uniformly for same-module and cross-module variants (Attila, 2026-10-27; ADR-031).
-     FeatureCatalog is the single discovery, admission and merge owner for the dispatcher, the Spring registrar and the JUnit extension; every refusal is one sorted FlagZenException independent of classpath order.
-     Conflicts fail fast at startup: duplicate metadata, duplicate variant values, undeclared values, null keys, non-canonical typed keys, contributions to condition-ordered features, contributions to pre-version-3 metadata, competing defaults.
-     A REQUIRED feature whose variants live elsewhere declares itself with the dedicated key flagzen:cross-module-variants or -Aflagzen.crossModuleVariants=on; startup then refuses it if a declared value is unimplemented (ADR-032).
-     Breaking changes accepted for 2.0.0: @Variant.booleanValue is boolean[] and a Variant enum on a typed feature is a compile error (Attila, 2026-10-28); VariantKey exposes only key builders.
-     M11 was closed outside DES (Attila, 2026-10-28) because DES records diverged from the commits.

## Delivered work
-     Nine behaviors on feature/flagzen-cross-module: cross-module dispatch, conflict refusals, startup completeness report, condition-ordered refusal, typed cross-module dispatch with canonical keys, cross-module default variant, cross-module REQUIRED declaration, refusal of contributions to older metadata, package-private variants in another package of the feature's module.
-     Two earlier behaviors folded in as guards because their behavior already worked: package-private variants in the feature's own package and in another module.
-     Whole-branch fixes: typed-feature enum rule, null-key refusal, documentation consistency; fixes for regressions found in review, including nested @Variant classes that no longer compiled.
-     Merged into the hooks branch; the release is numbered 2.0.0.

## Verification results
-     Every behavior: acceptance oracle red before implementation, source-blind examiner, independent acceptance review to APPROVE, full build, PITest at or above 80 percent, independent code review to APPROVE (behavior 7's last round asked only for an ADR wording fix, applied without a further round).
-     Whole-branch independent review: NEEDS_REVISION twice, then APPROVE.
-     2026-10-28, merged 2.0.0 branch: 801 tests, 0 failed, 27 skipped; PITest core 90 percent; every module with mutation testing at or above 80 percent.
-     DES Request-wide verify refused (acceptance evidence unavailable); not certified by DES.

## Problems
Applicability: applicable
Reason:     Delivery and tooling problems that shaped the outcome.
-     Three shared design rules (the declaration key, the pre-version-3 refusal, the duplicate-metadata refusal) were owned by no behavior after DESIGN and were found by reviewing the designs together.
-     Two behaviors already worked when their oracle was written; DES refuses an oracle that is not red first, so they became guards.
-     The craft step usually added no unit tests and twice committed or recorded work outside its scope; DES flagged legitimate test-helper edits as drift.
-     DES can replace a bound design only from a full manifest, which value-design turns never produce, so design amendments went into ADRs instead.
-     A tool hook wrote self-ignored .nwave audit directories beside edited files, including into test resources.

## Lessons
Applicability: applicable
Reason:     These change how the next multi-behavior feature is decomposed and verified.
-     Map every shared design rule to an owning behavior before DISTILL.
-     Check whether a behavior already works before DISTILL; behavior that already works belongs as a guard in another oracle.
-     Give reviewers the design decisions and product rulings, not only the public oracle text, or they flag grounded observations as unauthorized.
-     Unit-test what craft delivers and run PITest per behavior; review then sees covered code.
-     A whole-branch review after per-behavior reviews finds interactions between behaviors.

## Durable artifacts
- [product brief](docs/feature/flagzen-cross-module/brief.md)
- [shared design](docs/feature/flagzen-cross-module/architecture/brief.md)
- [ADR-031 contribution and merge](docs/adrs/ADR-031-cross-module-variant-contribution-and-merge.md)
- [ADR-032 compile-time declaration and diagnostics](docs/adrs/ADR-032-cross-module-compile-time-declaration-and-diagnostics.md)
- [acceptance oracles](tests/acceptance/flagzen-cross-module)
- [dispatcher reference](docs/site/reference/feature-dispatcher.md)
