# Probe — value 4 (duplicate / undeclared contributed variant refusal)

Run 2026-10-27 against HEAD 7b0d09c (value 1 designed, NOT yet crafted).
Host: Temurin OpenJDK 25.0.1. Classpath: flagzen-core-1.2.0-SNAPSHOT.jar + javapoet-1.13.0.

Question: can a startup refusal over contributions from two separate compilations be
observed through the real public driving port, inside the existing acceptance-test JVM,
WITHOUT putting the bad fixtures on the shared test runtime classpath (which would
poison every other runtime-dispatch scenario, because the catalog refusal is global)?

## Mechanism measured (logs-*.txt, run-*.txt)

1. Six independent `javac -proc:full -processor com.flagzen.processor.FlagZenProcessor`
   runs, each with its own `-d` output directory, all exit 0:
   - `apiV1`  — @Feature("checkout"), enum Variant {CLASSIC, STREAMLINED, PREMIUM, LEGACY}
   - `apiV2`  — same FQN, enum WITHOUT LEGACY
   - `implLegacy`   — package-private @Variant("LEGACY"), compiled against apiV1
   - `implDup1/2`   — two differently named public @Variant("STREAMLINED") classes,
                      compiled against apiV1 in two separate runs
   - `implUndeclared` — @Variant("NOPE") compiled against apiV2, whose enum does NOT
                      declare NOPE: **compiles with zero errors and zero warnings**
2. Each api run emits `{Feature}_FlagZenMetadata` + `META-INF/services/...FeatureMetadata`
   into its own output dir. Generated metadata reports `metadataVersion() = 2`,
   `variantSuppliers() = Map.of()`, and carries NO declared-values accessor.
3. Every impl run emits **nothing at all** — no class, no service file (value 1's
   measured gap, re-confirmed: `FlagZenProcessor.process` iterates @Feature only).
4. `URLClassLoader(badDirs, parent=app loader)` installed as the thread context
   classloader: `ServiceLoader.load(FeatureMetadata.class)` enumerates the isolated
   generated metadata, and (run-parent-coexist.txt) ALSO the parent-visible metadata,
   parent entries first — so existing fixtures stay visible and isolation is additive.
5. The feature interface loaded by the child and `FlagZenException`/`FeatureDispatcher`
   loaded by the parent coexist: the parent-loaded dispatcher resolves a child-loaded
   feature type and returns a working proxy.
6. `FlagZen.dispatcher(cfg -> cfg.provider(p))` — the PUBLIC facade — is reached under
   the swapped TCCL and builds the dispatcher (run-facade-*.txt).

## Pre-craft baseline (what the oracle sees before craft)

With two duplicate STREAMLINED contributions, or with an undeclared LEGACY
contribution, `FlagZen.dispatcher(...)` **constructs successfully, no refusal**, and the
only diagnostic arrives later, per dispatch, as
`UnmatchedVariantException: No variant matches flag value 'STREAMLINED' ... Known variants: `
— i.e. today the conflict is invisible at startup and surfaces as an unrelated-looking
dispatch failure. The oracle is therefore RED pre-craft for exactly the promised reason,
and needs no reference to any type that craft has yet to create.

## Load-bearing conclusions

- The acceptance substrate for this value is `javac` into per-module output directories
  plus an isolated `URLClassLoader` as TCCL. No new Gradle subproject, no second test
  task, no change to the shared test runtime classpath.
- `-proc:full` is required on JDK 25 (measured) — implicit annotation processing is off.
- An undeclared variant value in a variant-only module is NOT caught by javac today, so
  the startup refusal is reachable; the api-version-skew composition (contribute LEGACY
  against apiV1, run against apiV2) is a case no compile-time descriptor can ever catch,
  which keeps this value's observation durable against later ADR-032 work.
- Hand-written acceptance fixture metadata does not override a declared-values accessor,
  so a declared-values check keyed on "reported and non-empty" cannot fire for them.

## Not measured

- Behaviour inside a Gradle test JVM (the probe runs standalone java). The compiler
  classpath must therefore be a DECLARED input (system property set from
  `sourceSets.test.runtimeClasspath`), never an ambient read of `java.class.path`.
- GraalVM native-image: unchanged INDETERMINATE from the shared design.
