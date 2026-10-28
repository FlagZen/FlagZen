# Probe — value 9 (cross-module declaration for a REQUIRED feature), 2026-10-27

Run against HEAD 247c543 (values 1-8 DESIGNED, none crafted).
Host: Temurin OpenJDK 25.0.1 / javac 25.0.1 (env.txt).
Classpath: flagzen-core-1.2.0-SNAPSHOT.jar + javapoet-1.13.0 (same elements as the
value-4 probe recorded in .nwave/probes/value-4/env.txt).

## Fact needed

Value 9 promises that a REQUIRED @Feature whose declared Variant values are implemented
in OTHER modules COMPILES once it is declared cross-module. Three facts had to be
measured, not assumed, because each one fixes a link of the public-oracle chain:

1. What does javac do TODAY for that exact source? (the oracle's pre-craft RED)
2. Is `@SuppressWarnings("flagzen:cross-module-variants")` inert and silent today, so the
   dedicated key can be introduced without javac complaining about an unknown key?
3. Is `-Aflagzen.crossModuleVariants=on` tolerated today, and what is its observable?
4. On the error path, is any output generated at all? (decides whether the downgrade may
   `return` after warning, or must continue generating metadata)

## Method

`src/apiPlain` and `src/apiDeclared` hold the SAME feature — `@Feature("plan-tier",
fallback = REQUIRED)`, `enum Variant { BASIC, PREMIUM }`, no @Variant in its own
compilation — differing only by the `@SuppressWarnings("flagzen:cross-module-variants")`
line. Three `javac -proc:full -processor com.flagzen.processor.FlagZenProcessor` runs,
each into its own `-d` directory: plain, declared-by-key, declared-by-key plus the
project-wide `-A` option. Logs: `log-apiPlain.txt`, `log-apiDeclared.txt`,
`log-apiDeclaredOpt.txt`.

## Result

1. PLAIN — `exit=1`, two errors, one per declared value:
   `error: Feature "plan-tier" uses REQUIRED fallback but variant BASIC has no
   implementation.` and the same for `PREMIUM`. This is the gap value 9 closes and the
   oracle's pre-craft RED: Marco's api module cannot be compiled at all.
2. DECLARED (key present) — byte-identical outcome, `exit=1`, the same two errors.
   javac emitted NO diagnostic about the unrecognized `@SuppressWarnings` value. The
   dedicated key is therefore inert and silent today: introducing it breaks nothing and
   its effect after craft is attributable to FlagZen alone.
3. DECLARED + `-Aflagzen.crossModuleVariants=on` — the same two errors plus exactly one
   javac warning: `The following options were not recognized by any processor:
   '[flagzen.crossModuleVariants]'`. An undeclared `-A` option is a WARNING, never an
   error, so the option can be introduced without breaking a build that sets it early;
   after craft the option joins `@SupportedOptions` and that warning disappears.
4. `find out -type f` is EMPTY for all three runs. On the REQUIRED-coverage error path
   the processor `return`s before `generateCode` (FlagZenProcessor.java:141), and javac
   writes nothing at all — not even `PlanTier.class`.

## How this changes the design

- Fact 4 is load-bearing: the downgrade must WARN AND CONTINUE into `generateCode`, not
  warn and `return`. If it returned, no metadata and no service entry would exist, the
  feature would be invisible to `FeatureCatalog`, and the promised startup refusal could
  never fire — the slice would be unobservable by construction.
- Fact 1 gives the oracle its falsifier in the exact words a failing run will print.
- Facts 2 and 3 confirm both declaration channels can be introduced additively, and fact
  3 hands the oracle a second observable for the option channel.
