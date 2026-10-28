# ADR-027: Hook Failure Isolation and Surfacing

## Status

Accepted

## Context

US-2 / KPI-3: a hook that throws must never break, alter, or indefinitely delay dispatch; failures must be surfaced with the hook's identity and the exception, outside the dispatch call path; a broken hook must not silence other hooks. The acceptance property is absolute: for *any* combination of registered hooks, dispatch resolution equals hook-free resolution. `flagzen-core` has zero external runtime dependencies, so the default failure sink cannot be SLF4J or any logging library.

### Quality Attributes at Stake

- **Reliability (guardrail)**: blast radius of a broken hook is provably zero.
- **Observability**: the operator learns *which* hook failed and *how* -- programmatically capturable in acceptance tests.
- **Constitution**: zero external deps; a library must not own threads.

## Decision

All isolation lives in `DispatchHookNotifier` (ADR-024):

1. **Catch policy**: each hook invocation is wrapped; catch `Throwable`, **rethrow only `VirtualMachineError`** (OOM, StackOverflow, internal errors -- JVM integrity must never be swallowed). Other `Error`s are contained: a `NoClassDefFoundError` from a misdeployed hook jar is precisely the "broken hook" story.
2. **Containment**: after a failure, remaining hooks still receive the event (registration order preserved).
3. **Surfacing**: failures go to a `HookFailureHandler` functional interface -- `(DispatchHook hook, DispatchEvent event, Throwable failure)` -- configurable via `FlagZenConfiguration.hookFailureHandler(...)`. Default implementation logs the hook class name and exception at WARNING through JDK `System.Logger` (`"com.flagzen.hooks"`), which is zero-dependency and bridges to SLF4J/Log4j/JUL via standard providers. A throwing failure handler is swallowed outright -- no recursion, ever -- except for `VirtualMachineError`, which is rethrown exactly as in point 1 (amended 2026-10-27, see below).
4. **Delivery model**: synchronous, in registration order, on the dispatching thread. No timeouts, no executor: a library spawning or managing threads is a liability, and interruption cannot be imposed on arbitrary user code safely. "Hooks must be fast" is a documented SPI contract; the hook-present JMH budget (ADR-030) is its measurement. The KPI-3 property covers resolution correctness; latency added by a deliberately slow hook is the hook owner's responsibility.
5. Default handler logs **every** failure -- no deduplication or rate limiting in v1. Hidden suppression state surprises operators; users needing dedup plug their own handler.

## Alternatives Considered

### Alternative A: Deliver failures as meta-events to the other hooks

**Evaluation:**

- (-) Circular: who observes the observer's failure? No termination story, no default sink for the last hook standing.

**Rejected because**: structurally unsound.

### Alternative B: SLF4J as the default sink

**Evaluation:**

- (+) The ecosystem-standard facade
- (-) External runtime dependency in `flagzen-core` -- constitutionally forbidden; `System.Logger` reaches the same backends through JDK machinery.

**Rejected because**: zero-dependency constraint, with a JDK-native equivalent available.

### Alternative C: Async delivery with a bounded queue + worker thread

**Evaluation:**

- (+) Decouples hook latency from the dispatch path entirely
- (-) The library owns a thread (lifecycle, shutdown, classloader leaks in containers); needs a drop policy (violates the exact-count AC of US-3); breaks the simple registration-order guarantee

**Rejected because**: thread ownership and lost-update risk; synchronous ordered delivery makes the US-1/US-3 ACs true by construction.

### Alternative D: Per-hook timeout enforcement

**Evaluation:**

- (-) Requires either threads (Alternative C's problems) or uninterruptible cooperative checks that arbitrary user code will not honor

**Rejected because**: unenforceable without owning threads.

## Consequences

### Positive

- KPI-3 holds for every non-JVM-fatal failure mode, including linkage errors from broken hook deployments.
- Acceptance tests observe failures deterministically via a custom `HookFailureHandler`.
- Zero new dependencies; failure logs appear in whatever backend the application already uses.

### Negative

- A hook throwing on every event on a hot path produces one WARNING per dispatch -- log spam until the operator fixes or replaces the handler (accepted trade-off, documented).
- A deliberately slow hook slows dispatch; the library does not protect against it beyond documentation and benchmark visibility.

## Amendment (2026-10-27): handler-thrown `VirtualMachineError`

The original point 3 swallowed *everything* a failure handler threw, including a `VirtualMachineError`, while point 1 rethrows a hook-thrown one. An `OutOfMemoryError` raised inside the handler -- plausible, since the handler typically logs and allocates -- was therefore hidden, contradicting point 1's rationale that JVM integrity must never be swallowed. Found during the M8 slice-02 review (decision D12 of the 2026-07-16 delivery session).

`reportContained` now rethrows `VirtualMachineError` before swallowing. The no-recursion guarantee is unchanged: a rethrow propagates to the dispatch caller and never re-enters the handler.
