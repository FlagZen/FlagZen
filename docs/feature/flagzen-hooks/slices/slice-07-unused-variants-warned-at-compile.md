# Slice 07: Unused Variants Warned at Compile Time

- **Value statement**: Developer is warned at compile time about enum variants that can never dispatch.
- **Story / Job / KPI**: US-6 | JOB-004 (validated, score 14) | KPI-6
- **Effort**: <= 1 day

## Learning Hypothesis

The annotation processor already holds everything needed (enum values, `@Variant` registrations, fallback strategy) to warn on unimplemented enum values with zero false alarms on the fixed v1 taxonomy -- extending FlagZen's compile-time-safety differentiator without touching REQUIRED semantics.

## Scope

In: compile warning for each enum variant value lacking an `@Variant` implementation when fallback != REQUIRED; warning names the value and lists implemented ones; fully covered enums silent; REQUIRED unchanged (still an error).

Out: condition-shadowed/unreachable-variant detection and warning suppression (DESIGN inputs 3), runtime-unused variants (that is slice-04/06 territory -- runtime stats).

## Dependencies

None -- independent of the entire runtime track; may be pulled forward or parallelized (strongest validated job in this feature).

## Carpaccio Taste Tests

- [x] <= 1 day
- [x] End-to-end: annotated fixture -> compile -> warning in diagnostics (negative compilation test, first-class per architecture brief)
- [x] User-verifiable: Marco sees `warning: [flagzen] CheckoutFlow.Variant.PREMIUM has no @Variant implementation (implemented: CLASSIC, STREAMLINED)`
- [x] Dependency-free

## Demo

Compile a fixture with PREMIUM unimplemented under NOOP fallback -> warning shown; add the implementation -> silent build; switch to REQUIRED -> existing error, unchanged.

## UAT Coverage

US-6 all 3 scenarios (warned, silent when covered, REQUIRED untouched).
