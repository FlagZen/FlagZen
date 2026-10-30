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

Payload: `featureKey` (verbatim `@Feature` value), `outcome`, `variantValue` (the matched `@Variant` value; null unless `RESOLVED`; amended 2026-10-30, see below), `rawFlagValue` (nullable, provider-returned raw value as string). `rawFlagValue` is explicitly documented as **unbounded-cardinality** -- consumers must never key aggregations on it (the shipped statistics collector does not, ADR-028).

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

## Amendment (2026-10-30): `variantValue` names the matched variant, never the raw value

"The matched `@Variant` value" was implemented as the raw flag value for ordered dispatch and typed features. For an exact match the two coincide; for a `@Condition` or `@CloseTo` branch they do not. An `INT` feature with `when = @Condition(v >= 100)` fed per-user numbers reported every distinct number as `variantValue`, and the statistics collector (ADR-028), which keys its counters by it, grew one counter per distinct value without bound. The payload contract that `rawFlagValue` alone is unbounded was broken.

Decision (Attila, 2026-10-30):

- `variantValue` is the matched variant's **declared value in canonical form**, as `com.flagzen.spi.VariantKey` renders it (`"100"`, `"1.0"`, `"true"`).
- A **condition-only** variant declares no value; its `variantValue` is the variant class's **fully qualified (canonical) name**, for example `com.example.Quotas.Unlimited`.
- `rawFlagValue` is unchanged: the raw provider value.

Per dispatch path:

- **Map-based exact dispatch** (all types, including variants contributed by another module through the merged map): the variant map is looked up with the flag value itself, so a hit means the value equals the matched key; its string form is that canonical key. Unchanged.
- **Ordered dispatch**: an exact-value branch reports that variant's declared key; a `@CloseTo` branch reports the declared value's key, not the raw double; a condition branch reports the declared key if the variant also declares a value, else its class name. A variant declaring several values contributes one ordered branch per value, and each branch reports its own value.

The generated proxy passes the reported value as a compile-time string constant. Typed shapes call new `DispatchHookNotifier.resolved(featureKey, variantValue, primitive)` overloads, which stringify the raw value only when hooks are registered, so the hook-free path stays allocation-free.

Consequence: per-variant counters are bounded by the declared variants for every proxy shape, as ADR-028 assumes. A hook that relied on reading the raw value from `variantValue` must read `rawFlagValue` instead.
