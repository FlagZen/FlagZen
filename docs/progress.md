# FlagZen Progress Tracker

Progress against [project-brief.md](project-brief.md). Each milestone maps to an nWave feature-id for use with `/nw-deliver {feature-id}`, `/nw-design {feature-id}`, etc.

---

## Release Plan

|  Release   |              Milestones               |                                                  Theme                                                   |
| ---------- | ------------------------------------- | -------------------------------------------------------------------------------------------------------- |
| **v1.1.0** | M0, M1, M2, M3, M13, M4, M5 (partial) | Core library with typed dispatch, eval context, multi-value, Spring, env provider, one external provider |
| **v2.0.0** | M5 (remaining), M6, M8, M11           | Condition predicates, remaining providers, hooks, cross-module                                           |
| **v2.1.0** | M7, M9, M14                           | Reactive context, extended testing, variant dependency injection                                         |
| **v2.2.0** | M10                                   | CDI/Quarkus integration                                                                                  |

M12 (Documentation) is continuous — Javadoc and docs are updated with every release.

---

## v1.1.0 — Core Library

### M0: Core Polymorphic Dispatch — `flagzen`

**Status: DONE** | **Release: v1.1.0** | [Artifacts](feature/flagzen/)

- [x] `@Feature` annotation on interfaces
- [x] `@Variant` annotation on implementation classes
- [x] `@DefaultVariant` fallback annotation
- [x] `FallbackStrategy` enum (REQUIRED, EXCEPTION, NOOP)
- [x] Compile-time annotation processing (`FlagZenProcessor`)
- [x] Proxy generation via JavaPoet (zero runtime reflection)
- [x] Runtime proxy re-evaluates flag on every method call
- [x] `FeatureDispatcher` interface + `FlagZen` factory
- [x] `FlagProvider` SPI (`Optional<String> getString(String key)`)
- [x] `InMemoryFlagProvider` for dev/test
- [x] `FeatureMetadata` SPI for cross-package proxy discovery
- [x] `@Feature` rejected on classes (interfaces only)
- [x] `@Variant` value validated against inner `Variant` enum
- [x] Duplicate variant values rejected
- [x] REQUIRED strategy enforces complete enum coverage
- [x] `@DefaultVariant` satisfies REQUIRED for uncovered values
- [x] `@Variant` class must implement `@Feature` interface
- [x] Multi-feature variants (`@Variant(of=...)`, `@Repeatable`)
- [x] Free-form variant values accepted when no enum present
- [x] Generated proxy: descriptive `toString()`, zero reflection
- [x] Proxy follows runtime flag value changes (dynamic dispatch)
- [x] Singleton proxy per feature per dispatcher
- [x] Clear error when no `FlagProvider` configured
- [x] EXCEPTION fallback throws with known variants listed
- [x] NOOP fallback returns safe defaults (false, 0, null)
- [x] `@DefaultVariant` takes priority over fallback strategy
- [x] `@PinFlag` annotation (`@Repeatable`, pins variant per test)
- [x] `@FlagSource` loads flags from properties file
- [x] `TestFlagContext` programmatic pinning API
- [x] `FlagZenExtension` JUnit 5 extension
- [x] Feature interface parameter injection in tests
- [x] Pin isolation between parallel tests
- [x] Priority: `@PinFlag` > `@FlagSource` > provider
- [x] Gradle monorepo, CI/CD, Maven Central publishing, PITest

### M1: Evaluation Context — `flagzen-eval-context`

**Status: DONE** | **Release: v1.1.0** | [Artifacts](feature/flagzen-eval-context/)

- [x] `EvaluationContext` model (targeting key + attributes)
- [x] Explicit context parameter on `resolve()`
- [x] Block-scoped context (`FlagContext.run(ctx, () -> ...)`)
- [x] ThreadLocal carrier (ScopedValue deferred to R2)
- [x] `ContextAccessor` SPI implementation
- [x] Resolution order: explicit > accessor > scoped > default
- [x] Default context via `FlagZen.configure()`
- [x] Programmatic accessor registration
- [x] Null context rejection in `FlagContext.run()`

### M2: Typed Variants and Conditional API — `flagzen-typed-variants`

**Status: DONE** | **Release: v1.1.0** | Depends on: M0 | [Artifacts](feature/flagzen-typed-variants/)

#### Typed Polymorphic Dispatch

- [x] `FeatureType` enum (STRING, INT, BOOLEAN) — or inferred from `@Variant` attribute used
- [x] `@Feature(type = FeatureType.INT)` attribute (default STRING for backward compat)
- [x] `@Variant(intValue = 42)` for int-typed features
- [x] `@Variant(booleanValue = true)` for boolean-typed features
- [x] `@WhenTrue` / `@WhenFalse` convenience annotations (with `of` for multi-feature)
- [x] Compile-time validation: all variants of a feature use the same type
- [x] Compile-time validation: `@Variant` attribute matches `@Feature(type = ...)`
- [x] `@Variant(longValue = ...)` for long-typed features
- [x] `@Variant(doubleValue = @CloseTo(value = 0.3))` for double-typed features
- [x] `@CloseTo` annotation with `value` and `delta` (default 1e-10) for approximate double matching
- [x] `FeatureType` extended with LONG and DOUBLE
- [x] Proxy dispatches on typed value (int/long/boolean lookup, double approximate match)
- [x] REQUIRED strategy works with boolean features (exactly 2 variants: true + false)

#### Conditional API (Non-Polymorphic)

- [x] `FlagProvider.getBoolean(String key)` → `Optional<Boolean>`
- [x] `FlagProvider.getInt(String key)` → `OptionalInt`
- [x] `FlagProvider.getLong(String key)` → `OptionalLong`
- [x] `FlagProvider.getDouble(String key)` → `OptionalDouble`
- [x] `FlagProvider.getString(String key)` remains the primitive (typed methods delegate + parse)
- [x] Context-aware overloads for all typed methods

### M3: Environment Variable Provider — `flagzen-env`

**Status: DONE** | **Release: v1.1.0** | Depends on: M0 | [Artifacts](feature/flagzen-env/)

- [x] `EnvironmentVariableFlagProvider` implementing `FlagProvider`
- [x] Key-to-env-var mapping convention (e.g., `checkout-flow` -> `FLAGZEN_CHECKOUT_FLOW`)
- [x] ServiceLoader registration
- [x] `flagzen-key-mapping` module: `FlagKeyParser`, `FlagKeyParsers`, `FlagKeyFormat`, `FlagKeyFormats`
- [x] Built-in parsers: `screamingSnakeCase` (with/without prefix), `camelCase` (with/without prefix)
- [x] Built-in formatters: kebab, snake, camel, pascal, dot, colon case
- [x] Configurable prefix per parser
- [x] Custom lambda parsers and formatters
- [x] `ConflictStrategy` enum (WARN/ERROR) with cardinality-based defaults
- [x] First-access conflict warning

### M13: Multi-Value Variant Mapping — `flagzen-multi-value-variant`

**Status: DONE** | **Release: v1.1.0** | Depends on: M0 | [Artifacts](feature/flagzen-multi-value-variant/)

- [x] `@Variant(value = {"CLASSIC", "LEGACY"})` — `String[] value()` on @Variant (non-breaking: single string still works)
- [x] `@Variant(intValue = {3, 5})` — `int[] intValue()` for multi-value int dispatch
- [x] `@Variant(longValue = {1000L, 5000L})` — `long[] longValue()` for multi-value long dispatch
- [x] Repeated `@Variant` annotations on same class also supported (existing `@Repeatable`)
- [x] Processor registers implementation class under all specified values
- [x] Compile-time duplicate detection across multi-value arrays
- [x] Both syntaxes composable: array values + repeated annotations
- [x] `@CloseTo` overlap detection (inter-variant and intra-variant)

### M4: Spring Integration — `flagzen-spring`

**Status: DONE** | **Release: v1.1.0** | Depends on: M0 | [Artifacts](feature/flagzen-spring/)

- [x] `FlagZenAutoConfiguration` (Spring Boot 3.x auto-config via `AutoConfiguration.imports`)
- [x] `FeatureProxyRegistrar` + `FeatureProxyFactoryBean` for `@Autowired` injection of `@Feature` proxies
- [x] `FlagProvider` bean auto-detected from `ApplicationContext`
- [x] `InMemoryFlagProvider` fallback when no provider bean (with WARN log)
- [x] Conditional annotations (`@ConditionalOnMissingBean`) for FeatureDispatcher and FlagProvider
- [x] Startup diagnostics logging (INFO summary, DEBUG per-feature)

### M5: Provider Adapters — `flagzen-providers`

**Status: DONE** | **Release: v1.1.0 (partial), v2.0.0 (remaining)** | Depends on: M0 | [Artifacts](feature/flagzen-providers/)

- [x] `flagzen-openfeature` (OpenFeature SDK adapter) — **v1.1.0** (vendor-neutral, proves SPI)
- [x] `flagzen-launchdarkly` (LaunchDarkly SDK adapter) — v2.0.0
- [x] `flagzen-togglz` (Togglz adapter) — v2.0.0

### M12: Documentation — `flagzen-docs`

**Status: IN PROGRESS** | **Release: continuous** | Depends on: M0

Documentation is updated with every release. Each release adds docs for its new features.

#### One-Time Setup

- [x] `flagzen-examples` Gradle submodule (not published to Maven Central)
- [x] MkDocs Material site with GitHub Pages deployment (flagzen.com)
- [x] GitHub Actions workflow for automatic docs deployment

#### Per-Milestone Documentation

| Category       | M0 | M1 | M2 | M3 | M4 | M5 | M6 | M7 | M8 | M9 | M10 | M11 | M13 |
| -------------- | -- | -- | -- | -- | -- | -- | -- | -- | -- | -- | --- | --- | --- |
| Javadoc        | ok | ok | ok | ok | ok | ok | ok | -  | ok | -  | -   | ok  | ok  |
| README         | ok | ok | ok | ok | ok | ok | -  | -  | ok | -  | -   | -   | ok  |
| Docs site page | ok | ok | ok | ok | ok | ok | ok | -  | ok | -  | -   | ok  | ok  |
| Example        | ok | ok | ok | ok | -  | -  | ok | -  | ok | -  | -   | -   | ok  |
| Example tests  | ok | ok | ok | ok | -  | -  | ok | -  | ok | -  | -   | -   | ok  |

---

## v2.0.0 — Extended Dispatch and Providers

### M6: Condition Predicates — `flagzen-conditions`

**Status: DONE** | **Release: v2.0.0** | Depends on: M1 | [Artifacts](feature/flagzen-conditions/)

> **Note**: Condition predicates test the **flag value** (ranges, thresholds, patterns), not the evaluation context. Context-based targeting belongs in the flag provider (LaunchDarkly, OpenFeature, Togglz).

- [x] `@Condition(matches = X.class)` — predicate class reference
- [x] `@Condition(notMatches = X.class)` — negated predicate (mutually exclusive with `matches`)
- [x] `@Variant(when = @Condition(matches = HighRange.class), order = 2)` syntax
- [x] `order` on `@Variant` (not `@Condition`) — enables mixed exact-match + condition dispatch
- [x] `order` optional when unambiguous, mandatory when mixed or multiple conditions
- [x] Predicates use JDK interfaces: `Predicate<String>`, `IntPredicate`, `LongPredicate`, `DoublePredicate`
- [x] Compile-time validation: predicate type matches `@Feature(type = ...)` (e.g., INT → `IntPredicate`)
- [x] Exact matches and conditions can coexist on same `@Feature` (unified ordered dispatch, ADR-008)
- [x] Fallback to `@DefaultVariant` when no match
- [x] Interaction with `FallbackStrategy` when no match and no default
- [x] Proxy generation: ordered list evaluation when `order` present, map lookup when absent
- [x] Predicates instantiated via no-arg constructor (or DI when Spring module present)

### M8: Hooks and Observability — `flagzen-hooks`

**Status: DONE** (all 7 slices + feature-end verification complete 2026-07-17 on `feature/flagzen-hooks`; M12 docs done 2026-10-27; merged to main and finalized with a DES evolution document 2026-10-28 — see feature artifacts) | **Release: v2.0.0** | Depends on: M0 | [Artifacts](feature/flagzen-hooks/)

- [x] Hook SPI for dispatch events (metrics, structured logging)
- [x] Flag usage statistics collection
- [x] Dead flag detection
- [x] Compile-time warnings for unused variants
- [x] Hotspot analysis

### M11: Cross-Module and Edge Cases — `flagzen-cross-module`

**Status: DONE** (2026-10-28 on `feature/flagzen-cross-module`; nine behaviors, each with an acceptance oracle, an independent oracle review and an independent code review, plus a whole-branch review) | **Release: v2.0.0** | Depends on: M0 | [Artifacts](feature/flagzen-cross-module/)

- [x] Cross-module variant discovery at runtime
- [x] Package-private variant class support

---

## v2.1.0 — Reactive and Extended Testing

### M7: Reactive Context Propagation — `flagzen-reactive`

**Status: NOT STARTED** | **Release: v2.1.0** | Depends on: M1

- [ ] `flagzen-reactor` (Reactor `Context` for Spring WebFlux)
- [ ] `flagzen-mutiny` (Mutiny `Context` for Quarkus Reactive)

### M9: Extended Testing Support — `flagzen-test-extras`

**Status: NOT STARTED** | **Release: v2.1.0** | Depends on: M0

- [ ] `@FlagSource` for JSON format
- [ ] `@FlagSource` for YAML format
- [ ] JUnit 4 extension
- [ ] TestNG extension
- [ ] Test fixtures / helpers

### M14: Variant Dependency Injection — `flagzen-variant-injection`

**Status: NOT STARTED** | **Release: v2.1.0** | Depends on: M0, M4

Added 2026-10-30. FlagZen creates every variant with its no-arg constructor, so a variant cannot receive collaborators, including another feature's proxy, and in Spring a variant is not a bean. Today a variant reaches another feature through an application-owned dispatcher holder ([How to Use a Feature Inside a Variant](site/how-to/feature-composition.md)).

- [ ] Variant-instantiation SPI in core: a variant may take constructor dependencies, created through a pluggable factory, still without reflection in core
- [ ] Spring adapter: variants are created by the application context and receive injection, including other feature proxies
- [ ] `flagzen-test`: `@PinFlag` and `TestFlagContext` reach features used inside variants
- [ ] Decide variant lifecycle: a new instance per call (today) or a cached instance per variant

---

## v2.2.0 — Ecosystem Expansion

### M10: Additional DI Frameworks — `flagzen-cdi`

**Status: NOT STARTED** | **Release: v2.2.0** | Depends on: M4

- [ ] CDI integration
- [ ] Quarkus integration
