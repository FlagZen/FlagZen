# ADR-028: flagzen-hooks Module and Statistics Memory Model

## Status

Accepted

## Context

The hook SPI's shipped consumers -- usage statistics (US-3), dead-flag report (US-4), hotspot ranking (US-5) -- need a home and a memory model. Two constraints dominate: `flagzen-core` must stay a minimal kernel with zero external runtime dependencies, and long-running services must not accumulate unbounded state (DISCUSS red card: "statistics memory bounds"). Dependency direction is fixed by ADR-005: every module depends inward on core; core depends on nothing.

### Quality Attributes at Stake

- **Resource utilization**: bounded memory regardless of traffic volume and provider behavior.
- **Correctness under concurrency**: counts exact under concurrent dispatch (US-3 property: 8 threads x 1000 = exactly 8000).
- **Maintainability**: core stays the annotations + processor + dispatch kernel.

## Decision

**Module placement**: SPI types (`DispatchHook`, `DispatchEvent`, `DispatchOutcome`, `HookFailureHandler`) live in `flagzen-core` `com.flagzen.spi` -- forced, since generated proxies and the dispatcher reference the notifier and dependencies flow inward. Consumers live in a **new `flagzen-hooks` module** depending only on core, pure JDK (`ConcurrentHashMap`, `LongAdder`, `InstantSource`): `UsageStatisticsCollector` (implements `DispatchHook`), `UsageSnapshot` (immutable value), `DeadFlagReport` and `HotspotRanking` (pure functions over snapshot + the existing `FeatureMetadata` ServiceLoader inventory -- single source of truth makes the US-5 "ranking equals snapshot" AC true by construction).

**Memory model**: `ConcurrentHashMap<String featureKey, FeatureStats>` where `FeatureStats` holds per-variant `LongAdder` counters **keyed only by matched `@Variant` values**, a fixed array of `LongAdder` outcome buckets (one per `DispatchOutcome`), and a `volatile long` last-dispatched timestamp (racy last-write-wins is acceptable for "last seen"). Window start = collector construction `Instant` from an injected `InstantSource` (testable). Growth is O(features x declared variants), both compile-time bounded (features are bounded by the `FeatureMetadata` registry). The key invariant: the unbounded-cardinality `rawFlagValue` (ADR-026) is **never** a map key -- the "provider returns random strings, map grows forever" bug class is non-representable, not merely tested around. Snapshot queries materialize an immutable copy (sum adders); an empty snapshot with window start is a valid pre-traffic answer.

## Alternatives Considered

### Alternative A: Everything in `flagzen-core`

**Evaluation:**

- (+) One artifact fewer; stats code is pure JDK so no dependency violation
- (-) Core's mandate is the dispatch kernel; optional observation consumers are exactly the weight the extension-module philosophy (ADR-005, ADR-015 precedent) keeps out

**Rejected because**: kernel discipline, not technical necessity -- and the DISCUSS/journey artifacts already name `flagzen-hooks` as the module seam.

### Alternative B: Separate `flagzen-hooks-api` module for the SPI

**Evaluation:**

- (-) Core (dispatcher, generated code) would have to depend on it -- inverting the inward dependency rule

**Rejected because**: structurally impossible without breaking ADR-005.

### Alternative C: `synchronized` aggregation

**Evaluation:**

- (+) Trivially correct
- (-) Serializes the dispatch hot path under concurrency -- a direct KPI-2 threat on exactly the workload (checkout) the personas run

**Rejected because**: contention; `LongAdder` provides exact sums with striped, contention-friendly writes.

### Alternative D: Ring-buffer event log, aggregate on query

**Evaluation:**

- (+) Richer post-hoc analysis
- (-) Memory grows with traffic -> needs eviction -> re-imports the persistence problem that is explicitly out of scope

**Rejected because**: unbounded growth or lossy eviction, both contradicting the requirements.

## Consequences

### Positive

- Memory ceiling is a compile-time property of the consuming codebase (~100 features x 5 variants is well under 1 MB).
- Exact counts under contention; dead-flag and hotspot views can never disagree with the snapshot.
- Core diff for the consumers is zero; `flagzen-hooks` inherits the zero-external-dep property.

### Negative

- One more published artifact to version and document.
- Unmatched raw values are only countable per outcome bucket, not per distinct value -- distinct-value analysis is deliberately out (cardinality safety).
