# ADR-024: Dispatch Hook SPI and Proxy Emission

## Status

Accepted

## Context

M8 (flagzen-hooks, v2.0.0) requires every dispatch to emit an observable event carrying the feature key, the selected variant value, and the outcome kind (US-1, KPI-1). The dispatch outcome -- which variant matched, whether the default variant or NOOP fallback served, whether an exception is about to be thrown -- is decided exclusively inside the generated proxy's private `resolveVariant()` method. `FeatureDispatcher.resolve()` only returns a cached proxy singleton; the flag is re-evaluated on every proxy *method call* (ADR-004), so dispatcher-level interception cannot see per-call events.

### Quality Attributes at Stake

- **Performance (guardrail, KPI-2)**: hook-free dispatch must show no statistically significant regression vs the v1.1.x JMH baseline. The emission point sits on the hottest path in the library.
- **Reliability (guardrail, KPI-3)**: a misbehaving hook must never break, alter, or block dispatch (isolation contract is ADR-027's subject).
- **Maintainability**: isolation and fan-out logic must not be duplicated into every generated class in every user codebase.
- **Constitution**: zero runtime reflection in core; zero external runtime dependencies in core; hooks observe, never influence resolution.

## Decision

Emit from the **generated proxy**, through a single hand-written core-internal collaborator:

1. New SPI in `flagzen-core` `com.flagzen.spi`: `DispatchHook` (observe-only, `void` -- no return value can influence resolution), `DispatchEvent`, `DispatchOutcome` (taxonomy: ADR-026), `HookFailureHandler` (ADR-027).
2. New internal class `com.flagzen.internal.DispatchHookNotifier`: owns the registered-hook list, the invocation loop (registration order), per-hook failure isolation, and failure reporting. Generated code never contains isolation logic.
3. `ProxyGenerator` adds a notifier constructor parameter/field to every generated proxy and one notifier call at each `resolveVariant()` exit path, passing scalars already on the stack (flag key, matched variant value, raw flag value, outcome). The `DispatchEvent` object is constructed inside the notifier only when hooks are present.
4. Hook-free fast path: the dispatcher passes a static `NOOP` notifier singleton -- one monomorphic, JIT-inlineable interface call, zero allocation. The JMH gate (ADR-030) is the empirical proof of this claim, not a promise.
5. Registration: `FlagZenConfiguration.hook(DispatchHook)` -- appendable, order-preserving, `Objects.requireNonNull` at configuration time, immutable after dispatcher construction (per-dispatcher isolation: the proxy cache is per-dispatcher, so hooks are too).

## Alternatives Considered

### Alternative A: Decorate `FlagProvider`

Wrap the configured provider; every `get*` call is one resolution attempt.

**Evaluation:**

- (+) Zero code-generation changes
- (-) **Cannot satisfy the requirement**: the provider decorator sees only key + raw value. Variant matching, default-variant fallback, NOOP, and unmatched outcomes are decided *after* the provider returns, inside the proxy.

**Rejected because**: it cannot carry the variant value or outcome kind -- the core of US-1.

### Alternative B: Dynamic wrapper around the proxy

Intercept proxy method calls with `java.lang.reflect.Proxy`.

**Evaluation:**

- (-) Violates the zero-reflection constitution of `flagzen-core` outright.

**Rejected because**: constitutionally forbidden.

### Alternative C: Inline the hook loop into generated code

Generate the iteration + try/catch directly in each proxy.

**Evaluation:**

- (+) One fewer runtime class
- (-) Isolation logic duplicated into every generated class in every user build; a bug fix requires users to recompile; generated code balloons.

**Rejected because**: maintainability -- the notifier centralizes behavior that must be fixable in the library, not in user build outputs.

## Consequences

### Positive

- Every outcome the runtime can produce is observable, with values identical to `@Feature`/`@Variant` annotation values (journey integration checkpoint).
- Isolation, ordering, and failure surfacing live in exactly one auditable class.
- Zero-hook dispatch semantics and allocation profile are unchanged by construction, verified by benchmark.

### Negative

- `ProxyGenerator` gains ~10 mechanical emission sites (one per exit path per resolve-method shape) -- more generator surface to keep consistent.
- The proxy constructor signature grows; requires the `FeatureMetadata` SPI evolution decided in ADR-025.
- Hooks execute synchronously on the dispatch path; a slow hook slows dispatch (accepted, documented -- see ADR-027 for why timeouts are rejected).
