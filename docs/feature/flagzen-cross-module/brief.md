# Product brief

## Request
    M11: Cross-Module and Edge Cases (flagzen-cross-module), release v1.2.0, depends on M0. Requested items, verbatim from docs/progress.md: (1) Cross-module variant discovery at runtime; (2) Package-private variant class support.

## Outcomes
-     Marco Pellegrini (Java developer, modular multi-module codebase) sees a flag whose @Feature interface is compiled in one Gradle module dispatch to a @Variant implementation compiled in a different module.
-     Marco keeps a variant implementation class package-private, in its own module or in the feature's own package, and the flag still dispatches to it.
-     Marco learns that a declared variant value has no reachable implementation before the first dispatch, instead of discovering it from a production UnmatchedVariantException or a silent NOOP fallback.
-     Marco is never silently served the wrong behavior by a contribution FlagZen cannot honor: a conflicting, undeclared, or condition-ordered cross-module contribution stops the application with the contributor named.
-     OPEN: no business motivation for M11 is supplied in docs/progress.md or docs/project-brief.md. Left open rather than inferred.

## Scope

### In scope
-     Cross-module discovery of @Variant implementations for value-matched features, string-typed and typed (int, long, boolean, double).
-     Cross-module @DefaultVariant contributions.
-     Package-private @Variant classes, both in the feature's own package and in a different module or package.
-     Uniform variant-supplier generation: the supplier for a variant is always generated in that variant's own package and merged at startup, with no distinction between the same-module and cross-module cases.
-     Fail-fast startup diagnostics for a duplicate value contributed by two modules, for a contributed value the feature's Variant enum does not declare, and for multiple @DefaultVariant contributions for one feature.
-     A completeness diagnostic reporting a declared variant value with no reachable implementation before the first dispatch.
-     An explicit error when a cross-module variant targets a condition-ordered feature, naming the limitation rather than ignoring the contribution.
-     Test coverage for package-private variants, which currently does not exist anywhere in the project.
-     Preserving GraalVM native-image compatibility without requiring reflect-config.json entries for variants.
-     Correcting docs/site/explanation/zero-reflection.md, whose 'Cross-module variants: deferred to Release 2' claim and 'via startup validation' sentence this feature resolves.

### Out of scope
Applicability: applicable
Reason:     Boundaries taken from existing product authority (zero-reflection.md non-goals, project-brief non-goals) and from Attila's confirmed scope decisions of 2026-10-27.
-     Cross-module variants on condition-ordered features (M6) in v1.2.0: ordered proxies hold hardcoded variant and predicate fields and ignore the variants map. Such a contribution produces an explicit error; making ordered proxies uniform is a recorded follow-up.
-     Hot-adding or discovering a variant jar after build without recompiling anything: docs/site/explanation/zero-reflection.md declares truly dynamic plugin systems a non-goal and positions FlagZen for production backend systems.
-     Removing, replacing or reloading variants while the application runs.
-     A tiered @DefaultVariant override model (primary default wins over module-level fallbacks): recorded as a deferred option, addable later as a new annotation attribute without breaking the fail-fast rule shipped here.
-     OSGi, JPMS module-layer and custom classloader-hierarchy discovery.
-     Provider-side targeting rules; targeting belongs in the flag provider.
-     Any UI or dashboard: explicit project non-goal.

## Jobs to be done

### Human
_Not explored._

### LLM
- [confirmed] When my @Feature interface lives in a shared api module and its variant implementations live in the feature modules that own them, I want the flag to dispatch to those variants, so I can adopt polymorphic flag dispatch without collapsing my module boundaries. (JOB-015, added by Attila's decision of 2026-10-27)
- [confirmed] When a variant implementation is an internal detail of its module, I want to keep it package-private and still have it dispatched, so I can avoid widening my module's public API for a feature flag. (part of JOB-015)
- [confirmed] When I configure features and variants, I want configuration errors caught before production, so I can avoid runtime failures from incomplete variant coverage. (existing validated JOB-004, extended here to variants that are declared but unreachable across modules)
- [open] Whether a host-application author who expects consumers to supply variants is a served actor is unknown; no persona or discovery evidence exists.

## User journey

| Step | Human emotion | Status |
| --- | --- | --- |
| Marco declares the @Feature interface and its Variant enum in the shared api module. | not explored | confirmed |
| Marco implements each variant in the feature module that owns that behavior, keeping the implementation class package-private. | not explored | confirmed |
| Marco builds the application; variants visible in the feature's own compilation are still validated at compile time. | not explored | confirmed |
| Marco starts the application; contributions from every module on the classpath are merged, and a conflicting, undeclared, duplicate-default or condition-ordered contribution stops startup naming the contributor. | not explored | confirmed |
| Marco reads the completeness report and sees any declared variant value that no module implements. | not explored | confirmed |
| Marco flips the flag and observes the module-owned variant serving the request. | not explored | confirmed |

Qualitative journey arc (stated emotions; NOT measured intensity)
```text
[confirmed] 1. Marco declares the @Feature interface and its Variant enum in the shared api module.
    emotion: UNKNOWN (not explored)
    |
    v
[confirmed] 2. Marco implements each variant in the feature module that owns that behavior, keeping the implementation class package-private.
    emotion: UNKNOWN (not explored)
    |
    v
[confirmed] 3. Marco builds the application; variants visible in the feature's own compilation are still validated at compile time.
    emotion: UNKNOWN (not explored)
    |
    v
[confirmed] 4. Marco starts the application; contributions from every module on the classpath are merged, and a conflicting, undeclared, duplicate-default or condition-ordered contribution stops startup naming the contributor.
    emotion: UNKNOWN (not explored)
    |
    v
[confirmed] 5. Marco reads the completeness report and sees any declared variant value that no module implements.
    emotion: UNKNOWN (not explored)
    |
    v
[confirmed] 6. Marco flips the flag and observes the module-owned variant serving the request.
    emotion: UNKNOWN (not explored)
```

## Gherkin scenarios

### Flag dispatches to a variant owned by another module (confirmed)
```gherkin
Given the CheckoutFlow @Feature interface is compiled in the api module
And StreamlinedCheckout is a @Variant for "STREAMLINED" compiled in the checkout-impl module
And the flag provider returns "STREAMLINED" for "checkout-flow"
When the application dispatches a CheckoutFlow method call
Then the StreamlinedCheckout behavior from checkout-impl serves the call
```

### Module-internal variant stays out of the public API (confirmed)
```gherkin
Given StreamlinedCheckout is declared package-private in the checkout-impl module
And the flag provider returns "STREAMLINED" for "checkout-flow"
When the application dispatches a CheckoutFlow method call
Then the StreamlinedCheckout behavior serves the call
And no code outside the checkout-impl package can reference the StreamlinedCheckout type
```

### Package-private variant in the feature's own package stays dispatchable (confirmed)
```gherkin
Given ClassicCheckout is declared package-private in the same package as the CheckoutFlow @Feature
And the flag provider returns "CLASSIC" for "checkout-flow"
When the application dispatches a CheckoutFlow method call
Then the ClassicCheckout behavior serves the call
```

### Conflicting contributions from two modules stop startup (confirmed)
```gherkin
Given the checkout-impl module contributes an implementation for "STREAMLINED" of "checkout-flow"
And the checkout-legacy module also contributes an implementation for "STREAMLINED" of "checkout-flow"
When the application starts
Then startup fails naming both contributing classes and the conflicting value
And no dispatch silently chooses one of them
```

### Two modules contributing a default variant stop startup (confirmed)
```gherkin
Given the checkout-impl module contributes a @DefaultVariant for CheckoutFlow
And the checkout-legacy module also contributes a @DefaultVariant for CheckoutFlow
When the application starts
Then startup fails naming every contributing default-variant class
And no dispatch silently chooses one of them
```

### Cross-module variant on a condition-ordered feature is rejected, not ignored (confirmed)
```gherkin
Given the RetryBudget @Feature dispatches through ordered @Condition variants
And the payments-impl module contributes a @Variant for RetryBudget from another module
When the application is built and started
Then an explicit error names the condition-ordered limitation and the contributing class
And the contribution is never silently dropped
```

### Unreachable variant is reported before the first dispatch (confirmed)
```gherkin
Given CheckoutFlow declares the variant values CLASSIC, STREAMLINED and PREMIUM
And no module on the application's classpath contributes an implementation for PREMIUM
When Marco starts the application
Then PREMIUM is reported as having no reachable implementation
And the report names the feature and the missing value
```

### A typed feature dispatches to a variant owned by another module (confirmed)
```gherkin
Given the RetryBudget @Feature is declared with FeatureType.INT in the api module
And a @Variant for intValue 5 is compiled in the payments-impl module
And the flag provider returns 5 for "retry-budget"
When the application dispatches a RetryBudget method call
Then the payments-impl variant serves the call
```

### A REQUIRED feature declared cross-module compiles and refuses an unimplemented value at startup (confirmed)
```gherkin
Given the PlanTier @Feature uses REQUIRED fallback and declares Variant values BASIC and PREMIUM in the api module
And the api module declares PlanTier as cross-module
And a @Variant for "BASIC" is compiled in the billing-impl module
When the api module is compiled
Then compilation succeeds
When the application starts
Then startup stops naming PREMIUM as having no reachable implementation
```

### A contribution to a feature compiled by an older FlagZen stops startup (confirmed)
```gherkin
Given the LegacyCheckout @Feature was compiled by FlagZen 1.1
And a @Variant for "STREAMLINED" targeting LegacyCheckout is compiled with FlagZen 1.2 in another module
When the application starts
Then startup stops naming LegacyCheckout and the contributing class
And the message tells the developer to recompile the feature's module with FlagZen 1.2
```

### A package-private variant in another package of the same module dispatches (confirmed)
```gherkin
Given the CheckoutFlow @Feature interface is in package com.shop.api of the shop module
And HiddenCheckout is a package-private @Variant for "HIDDEN" in package com.shop.impl of the same module
When the shop module is compiled
Then compilation succeeds
When the flag provider returns "HIDDEN" for "checkout-flow" and the application dispatches a CheckoutFlow method call
Then the HiddenCheckout behavior serves the call
```

## Quint scenarios

_Not run: no Quint model was executed for this brief._

## Observations
-     A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module.
-     A @Variant class that is package-private in the feature's own package stays dispatchable, with the behavior locked by a test for the first time.
-     A @Variant class that is package-private in a different module from its @Feature stays dispatchable.
-     A duplicate variant value contributed by two modules, or a contributed value the feature's Variant enum does not declare, stops startup naming the contributing classes.
-     A declared variant value with no reachable implementation is reported before the first dispatch instead of failing at dispatch time.
-     A cross-module variant targeting a condition-ordered feature fails with an explicit error naming the limitation, instead of being silently ignored.
-     Cross-module variants dispatch for int, long, boolean and double features, not only string features.
-     A @DefaultVariant contributed from another module serves the fallback, and two modules contributing a default for one feature stop startup naming every contributor.
-     A REQUIRED feature whose Variant enum values are implemented in other modules compiles once it is declared cross-module, and startup refuses it when a declared value still has no reachable implementation.
-     A variant contribution targeting a feature compiled by a FlagZen version older than 1.2.0 stops startup naming the feature and the contributing class, instead of merging without the cross-module checks.
-     A package-private @Variant class in a different package of the feature's own module compiles and stays dispatchable.

## Decisions
-     CONFIRMED (existing authority, carried): zero runtime reflection on the dispatch path in flagzen-core, and no new runtime dependencies in core.
-     CONFIRMED (existing authority, carried): generated proxies are public classes with package-private constructors, emitted in the feature's package (ADR-001, ADR-007).
-     CONFIRMED by Attila 2026-10-27 (Q1): cross-module variants are discovered by merging contributions at startup over the existing FeatureMetadata ServiceLoader seam. The dispatch path stays reflection-free. Because compile-time completeness checking is no longer total, the completeness diagnostic is a required part of this feature, not an option.
-     CONFIRMED by Attila 2026-10-27 (Q2): uniform mechanism. The supplier for a variant is ALWAYS generated in that variant's own package and merged at startup, for same-module and cross-module variants and for public and package-private classes alike, with no generation-time branching. Product-visible consequences accepted: one additional generated contribution class and service entry per variant package; the startup merge runs for every feature; the dispatch path is unchanged because proxies already consume supplier maps; compile-time validation remains for variants visible in the feature's own compilation, while cross-module validation moves to startup. Mechanism details belong to DESIGN.
-     CONFIRMED by Attila 2026-10-27 (Q3): value-matched features (string and typed) and cross-module @DefaultVariant are in scope. Condition-ordered features (M6) are out of scope for v1.2.0 and produce an explicit error naming the limitation, so a cross-module variant is never silently ignored. Making ordered proxies uniform is a recorded follow-up.
-     CONFIRMED by Attila 2026-10-27 (Q4): conflicts fail fast at startup. A duplicate value contributed by two modules names both contributing classes. A contributed value the feature's Variant enum does not declare is rejected, naming the contributor.
-     CONFIRMED by Attila 2026-10-27: multiple @DefaultVariant contributions for one feature fail fast at startup, naming every contributor.
-     DEFERRED (recorded, Attila's own design): a tiered default-variant override where one primary or global default wins over module-level fallback defaults, multiple primaries are an error, and no primary with multiple fallbacks is an error. Addable later backward-compatibly as a new annotation attribute; the fail-fast rule above ships first.
-     CONFIRMED by Attila 2026-10-27: JOB-015 is added to docs/product/jobs.yaml for the modular-codebase circumstance. The completeness diagnostic traces to the existing validated JOB-004.
-     FACT (verified in code): FlagZenProcessor collects variants only from the current annotation-processing round, so a @Variant in another Gradle module is invisible to the generated proxy.
-     FACT (verified in code): DefaultFeatureDispatcher.createProxy passes metadata.variantSuppliers() into createProxy, so the variant map is already a parameter rather than being baked into the map-based proxy.
-     FACT (verified in code): condition-ordered proxies hardcode one variant and predicate field per variant and ignore the variants map, which is why cross-module variants cannot join them in v1.2.0.
-     FACT (host-verified): in production code ServiceLoader is used only for FeatureMetadata, in DefaultFeatureDispatcher, FeatureProxyRegistrar and FlagZenExtension. It is not used for FlagProvider or ContextAccessor.
-     FACT (host-verified): no test anywhere covers a package-private variant; every @Variant class in flagzen-core/src/test and flagzen-acceptance-tests is public.
-     INFERENCE (code read, never executed, and unverified by any test): a package-private @Variant in the feature's own package compiles and dispatches today, because generated code sits in that same package and references the variant only through a lambda. A package-private variant in another package fails as a javac error inside generated source. The uniform mechanism makes both cases work by construction rather than by this inference.
-     FACT (verified in code): the processor performs no variant visibility or no-arg-constructor validation, so these failures surface today as errors in generated code the developer did not write.
-     PROPOSAL for DESIGN (PO flag, not a blocker): keep the condition-ordered limitation a compile-time diagnostic wherever the contributing variant and its feature share a compilation, falling back to a startup error only for the genuinely cross-module case, so a source-level mistake is not reported only at runtime.
-     OPEN: the second candidate actor, a host-application author whose consumers supply variants, has no persona or discovery evidence in docs/product/ and remains unconfirmed.
-     NOTE: this feature adds no new walking skeleton. The flagzen feature's skeleton was established in M0; every value here extends it.
-     CONFIRMED by Attila 2026-10-27: value 9 owns the cross-module declaration (dedicated flagzen:cross-module-variants key and project-wide option, per the DESIGN ruling) and the startup refusal half of the completeness rule. Added after DESIGN of values 1-8 showed no slice owned it, so a REQUIRED feature with a Variant enum implemented elsewhere could not compile.
-     CONFIRMED by Attila 2026-10-27: value 10 owns the startup refusal of a contribution that targets pre-version-3 metadata (DESIGN ruling Q2). Added after DESIGN of value 9 reported it unowned; it is buildable only once value 9 generates version-3 metadata.
-     CONFIRMED by Attila 2026-10-27 (binding note for DISTILL and DELIVER): FeatureMetadata.declaredVariantValues() is Optional<List<String>> defaulting to Optional.empty(), as value 4 bound it, because an empty list cannot distinguish 'not reported' from 'declares no values'. Value 5's List<String> binding is superseded on this point; its oracle and craft use the Optional carrier.
-     CONFIRMED by Attila 2026-10-27: value 11 covers a package-private @Variant in another package of the feature's own module. Measured during value 1 review: today the feature's generated metadata references such a variant directly and the module fails to compile; identical before 1.2.0. Values 2 (same package) and 3 (other module) do not cover it.

## Values
| Observation | Dependencies |
| --- | --- |
| A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module. |  |
| A @Variant class that is package-private in the feature's own package stays dispatchable, with the behavior locked by a test for the first time. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module. |
| A @Variant class that is package-private in a different module from its @Feature stays dispatchable. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module., A @Variant class that is package-private in the feature's own package stays dispatchable, with the behavior locked by a test for the first time. |
| A duplicate variant value contributed by two modules, or a contributed value the feature's Variant enum does not declare, stops startup naming the contributing classes. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module. |
| A declared variant value with no reachable implementation is reported before the first dispatch instead of failing at dispatch time. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module. |
| A cross-module variant targeting a condition-ordered feature fails with an explicit error naming the limitation, instead of being silently ignored. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module. |
| Cross-module variants dispatch for int, long, boolean and double features, not only string features. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module. |
| A @DefaultVariant contributed from another module serves the fallback, and two modules contributing a default for one feature stop startup naming every contributor. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module., A duplicate variant value contributed by two modules, or a contributed value the feature's Variant enum does not declare, stops startup naming the contributing classes. |
| A REQUIRED feature whose Variant enum values are implemented in other modules compiles once it is declared cross-module, and startup refuses it when a declared value still has no reachable implementation. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module., A declared variant value with no reachable implementation is reported before the first dispatch instead of failing at dispatch time. |
| A variant contribution targeting a feature compiled by a FlagZen version older than 1.2.0 stops startup naming the feature and the contributing class, instead of merging without the cross-module checks. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module., A REQUIRED feature whose Variant enum values are implemented in other modules compiles once it is declared cross-module, and startup refuses it when a declared value still has no reachable implementation. |
| A package-private @Variant class in a different package of the feature's own module compiles and stays dispatchable. | A string-valued @Feature compiled in one Gradle module dispatches to a @Variant compiled in a different module., A @Variant class that is package-private in the feature's own package stays dispatchable, with the behavior locked by a test for the first time. |
