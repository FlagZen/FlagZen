# Probe — value 5 (startup completeness report), 2026-10-27

## Fact needed
Does `ServiceLoader.load(FeatureMetadata.class)` — the discovery call
`DefaultFeatureDispatcher.discoverMetadata` makes today and `FeatureCatalog.load()`
inherits — resolve providers through the THREAD CONTEXT classloader, so that
(a) the completeness report ranges over exactly the provider set the merge used, and
(b) an extra provider can be added for one scenario without leaking into the rest of
the JVM or splitting the `FeatureMetadata` / `FlagZenException` class identity?

## Method
`Probe.java` against the real `flagzen-core/build/classes/java/main`. One hand-written
provider on the app classpath; a second provider whose SERVICE FILE lives only in a
directory handed to a child `URLClassLoader(parent = app loader)` installed as the TCCL.

## Result (evidence.txt, evidence-svc-only.txt)
1. Baseline TCCL: 1 provider. With the child TCCL: 2 providers. After reset: 1 again —
   discovery honours the TCCL and the extra registration is fully reversible.
2. Both providers report `identity=true` and the SAME interface classloader
   (`AppClassLoader`): the provider class resolves parent-first, so `FeatureMetadata`
   has one identity and no `LinkageError` arises.
3. A `FlagZenException` thrown while the child loader was active was caught by the app's
   own `FlagZenException` class — no catch-identity hazard.
4. A service file naming a class the loader cannot see fails LOUD with
   `ServiceConfigurationError`, never silently.

## How this changed the design
It CONFIRMS that the report's scope is the TCCL provider set, which is what makes the
oracle's "exactly one WARNING record for the whole catalog build" assertion well defined.
It also shows the startup REFUSAL of a declared-cross-module feature (value 4 / the
declaration-key slice) is observable in-process without forking a JVM — recorded here so
that slice need not re-probe it. Value 5 itself does not use the child-loader mechanism:
its product-brief scenario has the application START and the gap REPORTED.
