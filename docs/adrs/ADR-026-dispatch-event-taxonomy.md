# ADR-026: Dispatch Event Taxonomy

## Status

Accepted

## Context

The hook SPI (ADR-024) needs a frozen public event shape. DISCUSS fixed only the minimum payload: feature key, variant value, outcome kind (US-1); slice-03 additionally requires fallback and unmatched-variant outcomes to be visible. The journey integration checkpoint mandates that emitted values equal the `@Feature`/`@Variant` annotation values verbatim -- no normalization. Every generated `resolveVariant()` (map-based and ordered, all five `FeatureType`s) shares one exit-path skeleton: value-present-and-matched, default-variant fallback, NOOP null, or throw.

### Quality Attributes at Stake

- **Functional suitability**: the taxonomy must cover every outcome the runtime can actually produce -- no invented states, no missing ones.
- **Performance**: the event must be allocatable lazily (only when hooks exist) and cheap.
- **Evolvability**: v1 freezes public API; extensions must be additive.

## Decision

One immutable `DispatchEvent` type plus one `DispatchOutcome` enum, mapped 1:1 to the existing exit paths:

| Outcome | Runtime path |
| --- | --- |
| `RESOLVED` | Flag value present, variant matched |
| `DEFAULT_VARIANT` | `@DefaultVariant` served (value missing or unmatched) |
| `NOOP_FALLBACK` | `FallbackStrategy.NOOP`, null-object behavior served |
| `UNMATCHED_VALUE` | Value present, no variant, EXCEPTION strategy -- thrown |
| `FLAG_MISSING` | No flag value, EXCEPTION strategy -- thrown |

Payload: `featureKey` (verbatim `@Feature` value), `outcome`, `variantValue` (the matched `@Variant` value; null unless `RESOLVED`), `rawFlagValue` (nullable, provider-returned raw value as string). `rawFlagValue` is explicitly documented as **unbounded-cardinality** -- consumers must never key aggregations on it (the shipped statistics collector does not, ADR-028).

Extension policy: `DispatchOutcome` may gain constants in minor releases; hook implementations must tolerate unknown kinds (documented on the SPI).

Provider errors are **not** an outcome kind in v1: provider exceptions propagate uncaught today, and observing them would require a generated try/catch that changes v1.1.x exception flow.

## Alternatives Considered

### Alternative A: Sealed interface with per-outcome record hierarchy

`ResolvedEvent`, `FallbackEvent`, `UnmatchedEvent`, ... under a sealed `DispatchEvent`.

**Evaluation:**

- (+) Exhaustive switch support for consumers
- (-) Six-plus public types frozen in v1 for zero additional information
- (-) Sealed hierarchies are *harder* to extend additively than an enum with a documented tolerance policy

**Rejected because**: over-engineered for an observe-only SPI; larger frozen surface.

### Alternative B: Include `PROVIDER_ERROR` now

**Evaluation:**

- (+) Completes the failure picture for operators
- (-) Requires generated try/catch around every provider call -- alters the v1.1.x exception flow that KPI-2/parity explicitly protect, for a scenario no story demands

**Rejected because**: parity risk without a driving requirement; the enum extension policy makes it a clean v1.3 addition.

### Alternative C: Carry a timestamp in the event

**Evaluation:**

- (-) A clock read per dispatch on the hot path, paid even by hooks that do not need it; the statistics collector clocks itself via an injected `InstantSource` (testable, paid only by that consumer)

**Rejected because**: cost placed on the wrong side of the seam.

## Consequences

### Positive

- Slice-01 and slice-03 fully covered; every emitted value equals its annotation value by construction.
- One small type to document and freeze; lazy allocation preserves the zero-hook fast path.

### Negative

- Operators cannot observe provider failures through hooks in v1 (they still surface as today's exceptions).
- The unknown-enum-tolerance contract is a documentation obligation on every hook author.
