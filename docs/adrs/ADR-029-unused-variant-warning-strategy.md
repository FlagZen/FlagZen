# ADR-029: Unused-Variant Warning Scope and Suppression

## Status

Accepted

## Context

US-6 / KPI-6: with `FallbackStrategy.NOOP` or `EXCEPTION`, a `Variant` enum value with no `@Variant` implementation compiles silently and ships a silent gap (the PREMIUM-no-op production incident in the story). The annotation processor already performs exactly this gap detection -- `VariantValidator.hasIncompleteVariantCoverage` -- but only as a compile ERROR under `FallbackStrategy.REQUIRED` without a `@DefaultVariant`. REQUIRED semantics must not change (hard constraint). A suppression story is required (Example Mapping red card): some teams declare enum values ahead of implementation intentionally.

### Quality Attributes at Stake

- **Reliability**: 100% of unimplemented enum values surfaced at build time (KPI-6).
- **Signal/noise**: warnings that fire on intentional designs get suppressed wholesale and die.
- **API stability**: diagnostics concerns should not grow permanent annotation API surface.

## Decision

**Scope (v1)**: warn -- `Diagnostic.Kind.WARNING`, message naming the value and listing implemented ones -- when a `Variant` enum value has no `@Variant` implementation AND no `@DefaultVariant` exists AND fallback is not REQUIRED. Rationale for the `@DefaultVariant` exemption (user-confirmed): a declared default is an explicit coverage decision -- serving it for unimplemented values is defined, intentional behavior, not a silent gap. REQUIRED-without-default keeps today's ERROR untouched; the warning fires precisely where the runtime would otherwise serve a NOOP null or throw.

**Suppression**: two standard idioms, zero new public API:

1. `@SuppressWarnings("flagzen:unused-variant")` on the `@Feature` interface -- checked manually by the processor (SOURCE retention is visible to annotation processors).
2. Global processor option `-Aflagzen.warn.unusedVariant=off`.

**Explicitly out of scope (v1)**: condition-shadowed / unreachable-variant detection. Reachability over arbitrary user `Predicate` classes is undecidable; even ordered-dispatch shadowing is decidable only for trivial exact-value-after-catch-all shapes. Partial detection would manufacture false confidence.

## Alternatives Considered

### Alternative A: New attribute on `@Feature` (e.g. `warnUnimplemented = false`)

**Evaluation:**

- (+) Discoverable in the IDE next to the fallback declaration
- (-) Permanent annotation API surface for a diagnostics concern; effectively impossible to deprecate later

**Rejected because**: `@SuppressWarnings` is the established Java idiom for exactly this.

### Alternative B: Global processor option only

**Evaluation:**

- (-) No per-feature escape hatch -- one intentional gap forces disabling the whole warning class project-wide

**Rejected because**: guarantees wholesale suppression, killing KPI-6 in practice.

### Alternative C: Warn on every unimplemented enum value, including `@DefaultVariant`-covered

**Evaluation:**

- (+) Wider coverage of the silent-gap class
- (-) Fires on intentional graceful-degradation designs; noise drives suppression churn

**Rejected because**: user decision 2026-07-16 -- a declared default is a declared decision.

## Consequences

### Positive

- The exact production bug class from US-6 becomes a named, listed build-time warning; fully covered enums stay silent; REQUIRED stays an error -- zero behavior change.
- Implementation is a small delta on existing, tested validator machinery.

### Negative

- Intentionally staged enum values need a one-line `@SuppressWarnings` (visible, greppable -- arguably a feature).
- Shadowed/unreachable variants remain undetected; revisit only with demand evidence.
