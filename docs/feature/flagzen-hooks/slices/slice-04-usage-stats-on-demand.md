# Slice 04: Usage Stats on Demand

- **Value statement**: Developer reads per-feature and per-variant usage counts with last-seen times on demand.
- **Story / Job / KPI**: US-3 | JOB-007 | KPI-4, KPI-2 (guardrail)
- **Effort**: <= 1 day

## Learning Hypothesis

Per-feature/per-variant aggregation can run on the hot path thread-safely (exact counts under concurrency) at acceptable overhead, exposed as a plain-data snapshot -- "the information for dashboards, not the dashboard".

## Scope

In: statistics collector consuming the hook SPI; snapshot with per-feature counts, per-variant counts, last-dispatched timestamps, observation-window start; empty-snapshot-before-traffic semantics.

Out: dead-flag comparison (slice-05), ranking (slice-06), persistence across restarts (out-of-scope), memory-bound tuning (DESIGN input 5).

## Dependencies

slice-01 (events to consume). Independent of 02/03 functionally, ordered after for contract stability.

## Carpaccio Taste Tests

- [x] <= 1 day
- [x] End-to-end: traffic -> snapshot query -> counts + timestamps readable
- [x] User-verifiable: Marco reads `checkout-flow: STREAMLINED=1080, CLASSIC=120, last=<time>`
- [x] Backward-only dependency (01)

## Demo

Dispatch `checkout-flow` 12 times across two pinned variants; query the snapshot; show per-variant counts, last-seen time, window start. Bonus: 8-thread concurrent dispatch, exact total.

## UAT Coverage

US-3 all 3 scenarios including the `@property` exact-counts invariant.
