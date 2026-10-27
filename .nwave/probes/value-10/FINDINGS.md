# Probe — value 10 (pre-1.2.0 target refusal)

Question the probe had to settle: **is the user observation reachable at all?**
The slice promises that a contribution aimed at a feature compiled by FlagZen
< 1.2.0 stops startup. That promise is empty if (a) such a contributing module
cannot be compiled in the first place, or (b) an unchecked merge against a
pre-1.2 target would not actually dispatch, i.e. the falsifier is not a real
alternative observation.

Host: see `env.txt` (JDK 25.0.1, `--release 17`, javapoet 1.13.0 on the
processorpath — `-processor` alone fails with "Could not instantiate an
instance of processor").

## 1. A pre-1.2 api module is constructible — `log-api-procnone.txt`

`javac -proc:none --release 17` over `src/api` exits 0 and writes exactly four
class files: the `@Feature` interface, its `Variant` enum, one local variant and
a HAND-WRITTEN `FeatureMetadata` that reports `metadataVersion() == 2`. No
`*_FlagZenMetadata` and no `*_FlagZenProxy` exist. This is the shape of a module
compiled by FlagZen 1.1.x, and `-proc:none` is REQUIRED: with the processor on,
a second generated metadata would claim the same feature type.

## 2. The contributing module compiles cleanly against it — `log-impl-processed.txt`

`javac -proc:full -processor com.flagzen.processor.FlagZenProcessor` over a
module holding only `@Variant(value="STREAMLINED", of=LegacyCheckout.class)`,
with the pre-1.2 api on the classpath, exits 0 with ZERO diagnostics and emits
only the variant's own class. Nothing at compile time notices the stale target.

## 3. `@Feature` is readable off the `-proc:none` class file — `log-feature-readable.txt`

```
Note: PROBE target=com.example.legacy.LegacyCheckout kind=INTERFACE hasFeature=true flagKey=legacy-checkout
```

CLASS retention survives `-proc:none`, so value 1's `ContributionGenerator` WILL
emit a contribution for this target. The refused state is therefore a state the
shipped generator really produces, not a hypothetical one.

## 4. The falsifier is a real, different observation — `run-STREAMLINED.log`, `run-CLASSIC.log`

Under a `URLClassLoader` installed as the thread context classloader over the
two fixture output directories:

```
SEEN metadata=com.example.legacy.LegacyCheckoutMetadata feature=com.example.legacy.LegacyCheckout metadataVersion=2 ownVariants=[CLASSIC]
TODAY flag=STREAMLINED threw=java.lang.IllegalStateException: unmatched: STREAMLINED
MERGED-NO-CHECK flag=STREAMLINED dispatch=streamlined-from-other-module
TODAY flag=CLASSIC dispatch=classic
MERGED-NO-CHECK flag=CLASSIC dispatch=classic
```

`MERGED-NO-CHECK` hands the legacy metadata a map that also holds the
cross-module supplier — the state value 1's merge produces. It dispatches to the
other module's class. So "merging without the cross-module checks" is an
observable, reachable behaviour and is the oracle's falsifier, not a figure of
speech. `TODAY flag=CLASSIC dispatch=classic` is the over-refusal guard: a
pre-1.2 target with NO contribution must keep dispatching.

## 5. Harness fact for the acceptance step

Invoking the resolved proxy through `proxy.getClass().getMethod(...)` throws
`IllegalAccessException` when the metadata returns a lambda. The step must
invoke through the FEATURE INTERFACE's `Method`, loaded from the isolated
classloader. Measured, then fixed, in `src/run/.../LegacyTargetProbe.java`.
