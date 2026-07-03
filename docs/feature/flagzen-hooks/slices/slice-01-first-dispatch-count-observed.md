# Slice 01: First Dispatch Count Observed (Walking Skeleton)

- **Value statement**: Operator sees a live count of flag dispatches through one registered hook.
- **Annotation**: @walking-skeleton -- keystone slice; thin value accepted.
- **Story / Job / KPI**: US-1 | JOB-014 | KPI-1, KPI-2
- **Effort**: <= 1 day

## Learning Hypothesis

Hooks can intercept the generated-proxy hot path with zero reflection, zero new core runtime dependencies, and no change to dispatch behavior. If this fails, the whole runtime track (slices 02-06) needs a different seam -- learn it first.

## Scope

In: `DispatchHook` SPI reachable from generated proxy code; hook registration via `FlagZen.configure()`; event carrying feature key + variant value on successful resolution; one in-memory counting hook; count queryable by the developer.

Out: error isolation (slice-02), fallback/unmatched events (slice-03), timestamps/window (slice-04), any reporting.

## Dependencies

None (M0 DONE).

## Carpaccio Taste Tests

- [x] <= 1 day
- [x] End-to-end vertical: configuration API -> generated proxy -> hook -> queryable count
- [x] User-verifiable: Mei-Lin reads a nonzero count after traffic
- [x] Dependency-free; every later runtime slice consumes this seam

## Demo

Register a counting hook, dispatch `checkout-flow` (provider pinned to STREAMLINED via `InMemoryFlagProvider`) 5 times, print the count: `checkout-flow: 5`.

## UAT Coverage

US-1 scenarios: "Operator sees which variant served a request", "Registration takes minimal code", "Dispatch without hooks is unchanged".
