# Architecture Brief

FlagZen is a Java 17+ **library** (not a service): a set of JAR artifacts consumed by
applications. It provides type-safe polymorphic dispatch for feature flags via
compile-time annotation processing and runtime proxy delegation. Full detail:
[architecture-design.md](../../feature/flagzen/design/architecture-design.md).

## For Acceptance Designer

**Driving ports** (entry points for tests):

- Public API: `@Feature` / `@Variant` / `@DefaultVariant` annotations, `FlagZen`
  factory (`FlagZen.dispatcher()` — the only factory; a `configure()` never existed,
  see flagzen-hooks Changed Assumptions 2026-07-16), `FeatureDispatcher.resolve()`
- The Java compiler: the annotation processor (`FlagZenProcessor`, discovered via
  `META-INF/services`) is driven by compiling annotated sources; all validation errors
  surface as compile diagnostics
- `FlagProvider` SPI (`Optional<String> getString(String key)`) and `ContextAccessor`
  SPI -- pluggable seams for flag sources and evaluation context
- JUnit 5: `@ExtendWith(FlagZenExtension.class)`, `@PinFlag`, `@FlagSource`,
  `TestFlagContext` parameter injection
- Spring Boot: auto-configuration via `AutoConfiguration.imports`; `@Autowired`
  injection of `@Feature` interfaces through generated `FeatureFactoryBean`s

**Test entry points**:

- Compile annotated fixtures to assert processor behavior (generated proxies,
  compile errors for invalid variants) -- negative compilation tests are first-class
- `InMemoryFlagProvider` (in core, `ConcurrentHashMap`-backed) for runtime dispatch
  tests without any extension module
- `flagzen-test` (`@PinFlag`, `TestFlagContext`) for flag-dependent behavior;
  thread-local isolation supports parallel execution
- Spring integration tests boot a context and assert bean injection and
  misconfiguration error paths
- Provider adapters (LaunchDarkly, Togglz, OpenFeature) are the highest-risk
  boundaries; contract tests against the FlagProvider SPI are the recommended pattern

## For Software Crafter

**Component boundaries** (Gradle submodules; dependencies flow inward to core):

- `flagzen-core` -- annotations, annotation processor + JavaPoet code generation,
  `FeatureDispatcher`, `FlagProvider`/`ContextAccessor` SPIs, `InMemoryFlagProvider`.
  ZERO external runtime dependencies; JavaPoet is compile-time only
- `flagzen-test` -- JUnit 5 extension (core + junit-jupiter-api)
- Providers: `flagzen-env` (+ `flagzen-key-mapping`), `flagzen-launchdarkly`,
  `flagzen-togglz`, `flagzen-openfeature` -- each implements the FlagProvider SPI,
  depends only on core plus its own SDK
- `flagzen-spring` -- Spring Boot auto-configuration, FactoryBean per `@Feature`
- `flagzen-reactor` / `flagzen-mutiny` -- ContextAccessor implementations for
  reactive context propagation
- No extension module depends on another extension module (enforced via Gradle
  constraints; ArchUnit guards package rules and cycle freedom)

**Key decisions** (full records live in [docs/adrs/](../../adrs/), the project's
permanent ADR home -- 23 ADRs, ADR-001 through ADR-023):

- One concrete proxy class generated per `@Feature` interface at compile time --
  no registry, no dynamic proxies, zero `java.lang.reflect` in core runtime code
- Generated proxies are public classes with package-private constructors; a
  generated `{Feature}_FlagZenMetadata` (ServiceLoader-registered `FeatureMetadata`)
  solves cross-package instantiation
- `FlagProvider` contract is string-only for Release 1; typed accessors are default
  methods layered on top
- `FeatureDispatcher` is an interface with a default factory; the implementation is
  internal (`com.flagzen.internal`, non-public)
- Proxies resolve the flag on every call (runtime flag changes need no re-injection);
  proxies are immutable and thread-safe, dispatcher caches singletons per feature
- Provider discovery: programmatic configuration beats ServiceLoader
  (explicit > implicit)
- Cross-module variant discovery is compile-time within a module only; cross-module
  validation is a runtime startup concern (deferred)
- Context resolution order: explicit parameter > reactive/accessor context >
  scoped (ScopedValue/ThreadLocal) > configured default

**Quality attributes** (priority order): maintainability and testability are
primary; performance (dispatch = map lookup + delegation), reliability
(compile-time validation + `FallbackStrategy`), and portability are secondary.
Mutation testing gate: >= 80% kill rate per module (PITest).

## Application Architecture

**Dispatch observability (M8, v1.2.0 -- flagzen-hooks).** `flagzen-core` gains an
observe-only `DispatchHook` SPI (`com.flagzen.spi`: `DispatchHook`, `DispatchEvent`,
`DispatchOutcome`, `HookFailureHandler`): every generated proxy's `resolveVariant()`
exit path notifies a per-dispatcher `DispatchHookNotifier` (internal composite owning
the hook loop, per-hook `Throwable` isolation with `VirtualMachineError` passthrough,
and a zero-allocation NOOP singleton for the hook-free fast path -- guarded by a JMH
baseline gate). Hooks register through the existing
`FlagZen.dispatcher(c -> c.provider(p).hook(h))` builder (order-preserving, null-hostile,
immutable after construction); hook plumbing reaches generated code via
binary-compatible `FeatureMetadata` default methods (`createProxy/4`,
`metadataVersion()` -- stale v1.1.x-generated classes keep dispatching and are loudly
diagnosed when hooks are registered). Consumers live in the new zero-external-dep
`flagzen-hooks` module: `UsageStatisticsCollector` (a `DispatchHook`; `LongAdder`
counters keyed only by declared `@Variant` values -- memory O(features x variants),
compile-time bounded) producing an immutable `UsageSnapshot`, from which
`DeadFlagReport` (vs the `FeatureMetadata` ServiceLoader inventory) and
`HotspotRanking` derive as pure functions. The annotation processor additionally warns
(suppressible via `@SuppressWarnings("flagzen:unused-variant")` or
`-Aflagzen.warn.unusedVariant=off`) about enum variant values with no `@Variant`
implementation when no `@DefaultVariant` exists and fallback is not REQUIRED --
REQUIRED keeps its compile ERROR. Decisions: ADR-024..ADR-030; feature detail:
`docs/feature/flagzen-hooks/feature-delta.md` (DESIGN sections, C4 diagrams).

## Changelog

- 2026-07-16 (flagzen-hooks): Added `## Application Architecture` -- DispatchHook SPI,
  DispatchHookNotifier, FeatureMetadata default-method evolution, new `flagzen-hooks`
  module, unused-variant compile warnings. ADR-024..ADR-030 added to `docs/adrs/`.
- 2026-07-03 (ssot-bootstrap): Initial brief distilled from
  `docs/feature/flagzen/design/architecture-design.md`. ADRs intentionally NOT
  copied into `docs/product/` -- `docs/adrs/` remains their permanent home per
  project convention.
