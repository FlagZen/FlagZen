# Slice 06: Hotspots Ranked

- **Value statement**: Developer sees which flags and variants are hottest, ranked by dispatch volume.
- **Story / Job / KPI**: US-5 | JOB-007 | KPI-4
- **Effort**: <= 1 day

## Learning Hypothesis

The usage snapshot already answers the hotspot question -- ranking plus per-variant distribution requires zero additional collection machinery, keeping one source of truth (shared artifact `usage_snapshot`).

## Scope

In: features ordered by dispatch volume with counts; per-variant distribution within each feature; numbers provably equal to the snapshot's.

Out: time-series/trends, percentile latencies, any new collection on the hot path.

## Dependencies

slice-04 (the snapshot).

## Carpaccio Taste Tests

- [x] <= 1 day
- [x] End-to-end: traffic -> ranking query -> ordered list with counts
- [x] User-verifiable: Marco reads `1. checkout-flow (1200) 2. payment-retry (800) 3. dark-mode (40)`
- [x] Backward-only dependency (04)

## Demo

Dispatch three features with distinct volumes; show the ranking, the 90/10 variant split inside the top feature, and equality with the raw snapshot counts.

## UAT Coverage

US-5 all 3 scenarios (ranking, variant distribution, snapshot consistency).
