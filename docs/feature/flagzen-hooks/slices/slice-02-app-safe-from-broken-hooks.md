# Slice 02: Application Safe from Broken Hooks

- **Value statement**: Application dispatch survives any misbehaving hook, and the operator learns the hook failed.
- **Story / Job / KPI**: US-2 | JOB-014 | KPI-3, KPI-2 (guardrail)
- **Effort**: <= 1 day

## Learning Hypothesis

A hard isolation contract (throwing hook never reaches the dispatch caller; failures surfaced out-of-band with hook identity) can be enforced at the emission point without measurable cost to hook-free dispatch. This contract is the production-adoption gate for the whole SPI.

## Scope

In: exception containment around hook invocation; failure surfacing with hook identity + exception, outside the dispatch call path; containment per-hook (one broken hook does not silence others); multiple-hook registration order preserved.

Out: timeouts/async execution for slow hooks (DESIGN decides if needed -- record as question if it surfaces), retry semantics.

## Dependencies

slice-01 (the seam).

## Carpaccio Taste Tests

- [x] <= 1 day
- [x] End-to-end: throwing hook registered -> dispatch completes -> failure visible
- [x] User-verifiable: Mei-Lin sees correct checkout behavior AND the hook-failure report
- [x] Backward-only dependency (01)

## Demo

Register a hook that throws NPE plus a healthy counting hook; dispatch 10 times; show: correct variant returned every time, counter reads 10, failure report names the broken hook.

## UAT Coverage

US-2 all 4 scenarios, including the `@property` dispatch-correctness invariant.
