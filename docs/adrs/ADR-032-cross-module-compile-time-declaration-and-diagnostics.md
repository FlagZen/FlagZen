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

4. **Cross-module contribution is DECLARED by the feature's author, never inferred.** The
   dependency direction forbids an api module from seeing its contributors, so nothing in
   its own compilation distinguishes "the implementations live elsewhere" from "the
   implementations were never written". Only the author knows, so the author says. Two
   channels, mirroring ADR-029's established pair exactly:

   - `@SuppressWarnings("flagzen:cross-module-variants")` on the `@Feature` interface, for
     one api module in an otherwise local build;
   - the project-wide `-Aflagzen.crossModuleVariants=on`, for a build that is cross-module
     throughout.

   The declaration is read off the `@Feature` interface being validated, never off the
   compilation or the processing round. One author's declaration must not silently remove
   a sibling feature's compile-time totality: a sibling in the same module that never said
   its variants live elsewhere can still prove its REQUIRED promise right there.

5. **A dedicated key, because a warning-suppression key must never change an error's
   severity.** `flagzen:unused-variant` keeps exactly its ADR-029 meaning, severity AND
   message text. Reusing it here would let an author suppress noise and lose REQUIRED
   totality -- the strongest guarantee this library offers -- without ever agreeing to.
   The cure for an ADR-029 warning that misreads a variant implemented elsewhere is the
   suppression decision 6 ships, not new prose in the warning.

6. **For a declared feature, the REQUIRED coverage ERROR becomes a WARNING, code
   generation CONTINUES, and the ADR-029 unused-variant warning is suppressed.**

   Continuing is not an implementation detail; it is the decision. Measured on javac
   25.0.1: a `REQUIRED` feature with no local `@Variant` today exits 1 and writes nothing
   at all -- no metadata, no proxy, no service entry. A downgrade that warned and then
   returned would leave the feature invisible to startup discovery, so the completeness
   check this declaration defers could never run, and the author would have traded a loud
   compile error for a feature that silently does not exist.

   The warning is not silence either. REQUIRED promises totality and the author has just
   been allowed to compile without proving it, so the warning names the flag key, the
   declared values with no implementation here, what is implemented, and the deferral of
   the check to startup -- WHAT, WHY and HOW, in `hasIncompleteVariantCoverage`'s own
   vocabulary. A declared NON-REQUIRED feature is silent instead: it promised nothing, so
   there is nothing to defer. That asymmetry is the whole reason the declaration needs its
   own key rather than reusing `flagzen:unused-variant`.

   **Not downgraded**: the BOOLEAN coverage error. A BOOLEAN feature's coverage is over
   `true`/`false` rather than over a `Variant` enum, so its metadata reports no declared
   values and the startup completeness report skips it. There is no startup backstop to
   defer that check to, and downgrading it would drop the REQUIRED guarantee outright
   instead of moving it. A REQUIRED BOOLEAN feature therefore still needs both variants,
   or a `@DefaultVariant`, in its own module.

7. **The declaration travels to the runtime on `FeatureMetadata.crossModuleDeclared()`,
   and generated metadata now stamps contract version 3.** `@Feature` is CLASS-retained,
   so `getAnnotation(Feature.class)` on a loaded feature interface returns null (measured)
   and no reflective lookup could recover the declaration; the metadata is the only
   channel. It is the sixth and final version-3 member (ADR-031 decision 4), so generated
   metadata now implements all of version 3 and the stamp is bumped from 2 to 3 --
   continuing to report 2 would make the SPI's own contract marker (ADR-025) lie about the
   jar it is stamped on. Added as a default method returning `false`, so metadata
   generated by FlagZen <= 1.1.x and every hand-written implementation keep linking.

8. **The startup completeness rule REFUSES instead of warning when, and only when, all
   four conditions hold**: the feature's fallback is `REQUIRED`, it declared itself
   cross-module, no default variant survives the merge, and a declared value has no
   implementation after the merge. `FlagZenException` from the catalog build, inside the
   dispatcher construction, before any proxy exists.

   The severity rule is consistent rather than narrowing, and the premise is measured
   rather than argued: a REQUIRED feature that declared NOTHING and has no default cannot
   be compiled at all unless every declared value was covered in its own compilation, so
   this branch can only ever fire for a declared cross-module feature. The non-declared
   case therefore stays a WARNING -- the honest outcome when the runtime cannot verify the
   premise a refusal would rest on. A non-REQUIRED feature with the identical gap promised
   no totality and is never refused.

   The refusal speaks the completeness report's vocabulary raised in severity, so one rule
   has one language on both sides of the split: the same two partitioned lists in the
   feature's declaration order, the same the `implemented:` label literal, and the same three
   remedies -- a `@Variant` from any module, a `@DefaultVariant`, or removing the value
   from the `Variant` enum.

9. **The rule is implemented twice, and this ADR is the single written authority for it.**
   The predicate "REQUIRED and no default and a declared value unimplemented" is evaluated
   in `VariantValidator` over round-local variants through javac's `Messager`, and in
   `VariantCompletenessReport` over the merged catalog through `FlagZenException`. The two
   cannot share code: `javax.lang.model` versus `java.lang.Class`, processor versus runtime
   package, different JVMs. The duplication is therefore carried deliberately, with this
   ADR as the join point both implementations cite, rather than hidden behind an
   abstraction that would have to span a compiler and a runtime.

10. **`GeneratedFeatureDescriptor` and every descriptor-driven javac diagnostic in the
    cross-module design are DESIGNED-NOT-BUILT.** No code emits or reads such a
    descriptor today. The diagnostics it was designed to carry -- an undeclared
    contributed value, a value-type mismatch read off the api jar's declared type, and a
    contribution to a condition-ordered target -- are each covered instead by a shipped
    startup refusal: the contributed-value admission and the duplicate-claim refusal
    (ADR-031), the canonical-key refusal, and the condition-ordered refusal. The
    value-type mismatch and the non-implementing `@DefaultVariant` are additionally caught
    in the contributing module's own build by decision 1, which needs no descriptor
    because `@Feature` is CLASS-retained. Anything written here in the present tense about
    a descriptor would be a designation with no producer, and the next reader would design
    on top of it.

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

- A declared REQUIRED feature's totality is no longer provable from its own build. The
  author reads a warning and the proof arrives at the first startup of an assembled
  classpath. That is strictly later than javac, and it is the price of the arrangement
  the declaration exists to permit.

- **A contributed default counts**: decision 8's "no default variant survives the
  merge" reads the merged default slot. `FeatureCatalog` hands the report both the
  feature's own default and whether another module contributes one, so a REQUIRED
  declared feature whose default comes from another module starts rather than being
  refused. Several refusable features are reported in one refusal, sorted by feature
  type name.

## Verification

- The contributing module's own build failing on a cross-module value-type mismatch:
  `tests/acceptance/flagzen-cross-module/milestone-7-typed-cross-module-dispatch.feature`.
- The disputed default reaching the operator as a startup refusal that names every
  contributor, in all three conflict shapes the design admits:
  `tests/acceptance/flagzen-cross-module/milestone-8-cross-module-default-variant.feature`.
- A cross-module `@DefaultVariant` that does not implement its feature, and one whose
  `of` names a type that is not a feature, each failing the contributing module's build
  with one error: `ContributionGenerationTest`.
- The startup refusal, its contributed-default exemption and its single sorted refusal
  for several features: `FeatureCatalogTest`.
- A declared REQUIRED feature compiling with a deferral warning, through either channel;
  an undeclared sibling in the same compilation still refused; and startup refusing,
  admitting a feature two modules complete, and admitting one its own default covers:
  `tests/acceptance/flagzen-cross-module/milestone-9-cross-module-required-declaration.feature`.
- A declared NON-REQUIRED feature staying silent about values implemented elsewhere, a
  declared REQUIRED feature's deferral warning, the declaration reaching the generated
  metadata through either channel, and the contract version-3 stamp:
  `CrossModuleDeclarationTest`.

## Related Decisions

- ADR-031: the runtime half -- the contribution SPIs, the merge algebra, and the startup
  refusals this ADR defers to.
- ADR-029: `flagzen:unused-variant` keeps exactly its existing meaning; a
  warning-suppression key must never change an error's severity.
- ADR-025: `FeatureMetadata` SPI evolution by default methods only.
