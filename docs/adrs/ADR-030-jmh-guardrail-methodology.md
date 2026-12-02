# ADR-030: JMH Guardrail Methodology

## Status

Accepted

## Context

KPI-2 (guardrail): hook-free applications must dispatch with no statistically significant regression vs the pre-change v1.1.x JMH baseline -- "to be captured before implementation". No JMH harness exists anywhere in the repository (verified: no JMH reference in any build file or `dev/`). Without a committed baseline measured from v1.1.x code, KPI-2 is unmeasurable and the fast-path claims of ADR-024 (NOOP notifier is free) remain assertions. The journey also names "slow hook on the hot path" as a failure mode needing a defined budget.

### Quality Attributes at Stake

- **Performance (guardrail)**: the hot path is the product's credibility; regressions must be caught by measurement, not review.
- **CI robustness**: absolute nanosecond gates on shared/variable hardware produce false reds.

## Decision

1. **New non-publishable `flagzen-benchmarks` module**: JMH via the `me.champeau.jmh` Gradle plugin (Apache-2.0); JMH itself is GPL-2.0 WITH Classpath-exception -- dev-only, never a runtime dependency, never published. The module joins `flagzen-acceptance-tests`/`flagzen-examples` in the PITest exclusion set.
2. **Benchmarks**: dispatcher `resolve()` + proxy method call for at least STRING map-based and ordered dispatch; variants with zero hooks, one no-op hook, and the statistics collector registered.
3. **Sequencing (non-negotiable)**: the first DELIVER commit creates the harness and runs it against current main (v1.1.x dispatch code); results JSON is committed to `dev/benchmarks/baseline-v1.1.x.json`. Only after the baseline is committed may any hook change land.
4. **Two-tier budget** (user-accepted):
   - **Gate**: hook-free v2.0 vs the committed v1.1.x baseline -- no statistically significant regression (JMH confidence intervals, overlap test). Relative, hence hardware-robust.
   - **Informational**: one registered no-op hook adds <= 50 ns mean per dispatch on the reference machine. Recorded and trended, not gating. The 50 ns figure is a provisional estimate, to be confirmed or revised against the measured baseline (user decision 2026-07-16).

## Alternatives Considered

### Alternative A: Absolute nanosecond gates for both modes

**Evaluation:**

- (+) Simple to state
- (-) Shared/CI hardware variance guarantees false reds; teams then ignore the gate

**Rejected because**: a gate that cries wolf protects nothing.

### Alternative B: Gate hook-free only, no hook-present budget

**Evaluation:**

- (+) Cheapest; KPI-2 verbatim
- (-) Leaves the journey's "slow hook seam" failure mode with no quantified expectation at all

**Rejected because**: the informational budget costs one extra benchmark variant and gives the number a home.

### Alternative C: Benchmarks inside `flagzen-core` test sourceset

**Evaluation:**

- (-) Mixes GPL-2.0+CE tooling into a published module's build; pollutes core's test dependencies; JMH annotation processing interferes with the module's own processor testing

**Rejected because**: isolation of concerns and license hygiene favor a dedicated non-published module.

## Consequences

### Positive

- KPI-2 becomes mechanically checkable; the ADR-024 fast-path design is empirically probed, not trusted.
- A permanent dispatch benchmark harness outlives this feature (M7 reactive work will want it).

### Negative

- Benchmark runs lengthen CI (mitigable: scheduled/manual job rather than per-PR).
- The committed baseline is hardware-specific; regenerating it on new reference hardware requires re-running against a v1.1.x checkout (procedure documented in the module README).

## Amendment (2026-12-02): Accept a Measured Sub-Nanosecond Hook-Free Overhead

The 2.0.0 release check failed the gate as written. Both runs were on one machine (Apple M4 Max, macOS 27.0.1, Temurin 25.0.5) with the same benchmark source. The v1.1.x baseline commit (949515b) was re-run next to the 2.0.0 candidate (ns/op, 99.9% CI):

| Benchmark | v1.1.x | 2.0.0 | Delta |
| --- | --- | --- | --- |
| `stringMapDispatch` | 3.737 ± 0.138 | 4.309 ± 0.109 | +0.57 ns (+15%) |
| `conditionOrderedIntDispatch` | 4.898 ± 0.023 | 5.491 ± 0.054 | +0.59 ns (+12%) |
| `dispatcherResolve` | 3.887 ± 0.020 | 3.039 ± 0.015 | −0.85 ns (−22%) |

The confidence intervals don't overlap, and a second 2.0.0 run reproduced the figures, so the difference is a real effect, not noise. Both per-call paths gain the same fixed amount. The source isn't investigated; the dispatch-hook notification on the hot path is the likely candidate.

**Decision (user, 2026-12-02):** accept the overhead for 2.0.0. The gate changes in two ways:

1. **Same-environment comparison.** The committed July baseline drifted by about 2% across an OS and JDK update, so it isn't hardware-robust in practice. The gate compares the candidate against the v1.1.x baseline commit re-run on the same machine, JDK and day. The committed baseline files stay as records.
2. **Absolute tolerance.** Hook-free dispatch may add at most **1 ns/op** per proxy call over v1.1.x. A statistically significant difference within that tolerance passes. The tolerance applies to `stringMapDispatch` and `conditionOrderedIntDispatch`; `dispatcherResolve` must not get slower.

The 2.0.0 results are in `dev/benchmarks/results-v2.0.0.json`. The same-day v1.1.x re-run is in `dev/benchmarks/baseline-v1.1.x-2026-12-02.json`.
