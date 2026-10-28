# Slice 03: Fallbacks and Mismatches Visible

- **Value statement**: Operator sees fallback and unmatched-variant outcomes, not only successful resolutions.
- **Story / Job / KPI**: US-1 (event completeness) | JOB-014 | KPI-1
- **Effort**: <= 1 day

## Learning Hypothesis

The event taxonomy (successful resolution, default-variant fallback, unmatched value) covers what operators need to diagnose flag misbehavior without leaking dispatcher internals. Taxonomy finalized in DESIGN (Pre-requisites input 1); this slice proves the outcome-kind dimension end-to-end.

## Scope

In: events distinguish outcome kind -- resolved-to-variant, default-variant used, unmatched value (per existing `FallbackStrategy` semantics); feature key + offending flag value carried for unmatched events.

Out: provider-error taxonomy details beyond what `FlagProvider` already exposes (DESIGN input), new fallback behavior of any kind (hooks observe, never influence).

## Dependencies

slice-01 (event emission), slice-02 (isolation contract in place before widening the surface).

## Carpaccio Taste Tests

- [x] <= 1 day
- [x] End-to-end: provider returns an unknown value -> hook receives an unmatched-outcome event
- [x] User-verifiable: Mei-Lin's log distinguishes "resolved STREAMLINED" from "fell back to default"
- [x] Backward-only dependencies (01, 02)

## Demo

Pin `checkout-flow` to "TURBO" (no such variant, @DefaultVariant present); dispatch; show the hook event reporting a default-variant outcome with the offending value "TURBO".

## UAT Coverage

Extends US-1 event-content ACs to non-happy outcomes; journey step 2 failure mode "Fallback/unmatched outcomes invisible".
