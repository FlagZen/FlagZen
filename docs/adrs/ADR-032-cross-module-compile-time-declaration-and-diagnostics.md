# ADR-032: Cross-Module Compile-Time Declaration and Diagnostics

## Status

Accepted

## Context

ADR-031 records the runtime half of cross-module contribution: the SPIs, the merge
algebra, `FeatureCatalog` as sole owner, and the startup refusals. This ADR records the
build-time half -- which cross-module mistakes a module's own compilation can refuse,
which it cannot, and where the boundary between a compile-time error and a startup
refusal falls.

The constraint behind every decision here is the dependency direction. An api module
publishing a `@Feature` cannot see its contributors at compile time; that is the point of
publishing an api module. So a contributing module can be told about the api, and the api
can never be told about its contributors.

### Quality Attributes at Stake

- **Honesty of guarantees**: a compile-time gate must not teach a guarantee it can only
  give for some of the cases it appears to cover.
- **Locality**: a mistake should be refused by the build of the module that made it.
- **Determinism**: what cannot be decided at compile time must be decided at startup from
  the classpath's content, never from the order it is read in.

## Decision

1. **The contributing module's own build refuses what it can read off the api jar.**
   `@Feature` has CLASS retention, so a contributing module compiled against a dependency
   jar can read the target's declared flag type and its `@Feature` presence exactly as the
   feature's own module can. Two refusals are made there and reported on the contributing
   element: a `@Variant` whose value attribute does not match the target's declared type
   (ADR-031 decision 23), and a `@DefaultVariant` class that does not implement the target
   feature interface (ADR-031 decision 27). Each is made in the contribution pass ONLY
   when the target was not compiled in the same round; otherwise the feature pass makes
   the same report, and making it twice would read as two defects.

2. **No compile-time gate and no `GeneratedFeatureDescriptor` field are added for the
   DEFAULT-slot conflict.** This is a deliberate non-decision, recorded so a later slice
   does not read the silence as an omission.

   A default-slot conflict has three shapes: api-versus-contributor (the feature's own
   module holds a `@DefaultVariant` and another module contributes one),
   contributor-versus-contributor (two separate modules each contribute one), and
   two-in-one-compilation. Only the first is compile-detectable, because only there does
   the contributing module have the competing claim on its own classpath. A gate covering
   one shape of three would teach developers that the build catches default disputes,
   which is false in the two shapes that actually motivate cross-module contribution.
   The one runtime rule in ADR-031 decision 29 names all three loudly, at startup, before
   any proxy exists.

3. **A startup refusal is the honest home for any claim whose premise spans modules.**
   Where the compile-time premise cannot be verified from one module's classpath, the
   refusal moves to catalog build rather than being weakened into a warning that asserts
   a fact nobody checked. Such a refusal is a function of what the classpath CONTAINS,
   never of the order it is read in, so two operators on one defect read one message.

## Alternatives Considered

### Alternative A: A compile-time gate for the api-versus-contributor default conflict

**Evaluation:** rejected. It is implementable -- the contributing module can read the
target's baked default off the api jar -- and that is precisely the problem. It would
refuse one of the three conflict shapes while leaving the two cross-module shapes to
startup, so a green build would be read as "no default dispute" when it means "no default
dispute of the one shape that happens to be local". A gate that is right about a third of
its apparent scope is worse than no gate, because it removes the reason to read the
startup refusal.

### Alternative B: Carry the default's class name on `GeneratedFeatureDescriptor`

**Evaluation:** rejected for this slice. It is the mechanism Alternative A would need, so
it inherits Alternative A's objection, and it buys nothing the runtime
`FeatureMetadata.defaultVariantClassName()` does not already provide for the merge.

## Consequences

### Positive

- The build refuses exactly the mistakes one module's own classpath can prove, and says
  so where the author made them.
- Every default-slot dispute reaches the operator through one rule and one message shape,
  whatever combination of modules produced it.

### Negative

- A default dispute between an api module and one contributor is not caught until startup,
  even though it could have been. The cost is one failed startup instead of one failed
  build; the benefit is that the guarantee the build gives is the guarantee it has.

## Verification

- The contributing module's own build failing on a cross-module value-type mismatch:
  `tests/acceptance/flagzen-cross-module/milestone-7-typed-cross-module-dispatch.feature`.
- The disputed default reaching the operator as a startup refusal that names every
  contributor, in all three conflict shapes the design admits:
  `tests/acceptance/flagzen-cross-module/milestone-8-cross-module-default-variant.feature`.
- A cross-module `@DefaultVariant` that does not implement its feature, and one whose
  `of` names a type that is not a feature, each failing the contributing module's build
  with one error: `ContributionGenerationTest`.

## Related Decisions

- ADR-031: the runtime half -- the contribution SPIs, the merge algebra, and the startup
  refusals this ADR defers to.
- ADR-029: `flagzen:unused-variant` keeps exactly its existing meaning; a
  warning-suppression key must never change an error's severity.
- ADR-025: `FeatureMetadata` SPI evolution by default methods only.
