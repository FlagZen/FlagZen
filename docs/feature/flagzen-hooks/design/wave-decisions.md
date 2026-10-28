# Wave Decisions — flagzen-hooks (DESIGN)

## Locked Wave-Entry Decisions (user, 2026-07-16)

| # | Decision | Value |
| --- | --- | --- |
| 1 | Interaction mode | Propose (options + trade-offs, user picks) |
| 2 | Density | Lean, Tier-1 [REF] |
| 3 | Stress analysis | Off (no --residuality) |
| 4 | Diagram format | Mermaid C4 (L1 + L2; L3 skipped, no 5+-component subsystem) |

## Prior-Wave Consultation

Read: feature-delta (DISCUSS, self-contained), discuss/wave-decisions.md, discuss/jtbd-analysis (via delta reconciliation), SSOT architecture brief, journey `flag-observability.yaml`, ADR-004/ADR-005 (via brief), and the actual code seams: `FlagZen`, `FeatureDispatcher`, `DefaultFeatureDispatcher`, `FeatureMetadata`, `ProxyGenerator`, `MetadataGenerator`, `VariantValidator`, `FlagZenProcessor`, `Feature`, `FlagZenAutoConfiguration`, module list (`settings.gradle.kts`).

## Key Decisions (all recommendations user-accepted 2026-07-16)

| ID | Decision | Verdict |
| --- | --- | --- |
| D1 | Event taxonomy | Single `DispatchEvent` + `DispatchOutcome` enum (RESOLVED, DEFAULT_VARIANT, NOOP_FALLBACK, UNMATCHED_VALUE, FLAG_MISSING); PROVIDER_ERROR deferred (ADR-026) |
| D2 | Overhead NFR | Relative JMH gate (hook-free vs v1.1.x baseline) + informational 50 ns/dispatch hook-present budget (provisional); baseline BEFORE implementation (ADR-030) |
| D3 | Warning taxonomy | Unimplemented enum values only; no warning when `@DefaultVariant` covers; `@SuppressWarnings("flagzen:unused-variant")` + `-Aflagzen.warn.unusedVariant=off`; condition-shadow detection rejected (ADR-029) |
| D4 | Module placement | SPI in flagzen-core `com.flagzen.spi`; consumers in NEW `flagzen-hooks` module (ADR-028) |
| D5 | Statistics memory | `ConcurrentHashMap` + `LongAdder`, keys bounded to declared `@Variant` values; O(features x variants) (ADR-028) |
| D6 | Wiring + SPI evolution | Generated-proxy emission via internal `DispatchHookNotifier`; `FeatureMetadata` default methods `createProxy/4` + `metadataVersion()` (ADR-024, ADR-025) |
| D7 | Failure isolation | Catch `Throwable` minus `VirtualMachineError`; `HookFailureHandler`, default JDK `System.Logger`; synchronous ordered delivery, no timeouts (ADR-027) |
| D8 | Spring seam | `ObjectProvider<DispatchHook>` beans wired in auto-config; NO stats auto-registration |
| D9 | Naming | Keep `FlagZen.dispatcher()`; phantom `configure()` corrected upstream (upstream-changes.md) |

## Architecture Summary

Modular monolith (Gradle monorepo), ports-and-adapters, dependencies inward to core — unchanged. Delta: observe-only `DispatchHook` SPI on the generated-proxy hot path with a zero-allocation no-op fast path; new `flagzen-hooks` consumer module (pure JDK); compile-time warning path reusing existing validator machinery; new non-publishable `flagzen-benchmarks` module. Full text: `docs/product/architecture/brief.md` `## Application Architecture`; C4 L1+L2 in the feature-delta DESIGN section.

## Reuse Analysis

Canonical gate-form table: `docs/feature/flagzen-hooks/feature-delta.md` `## Reuse Analysis` — 8 EXTEND rows (all touched core/spring seams), 5 CREATE_NEW rows (SPI types, notifier, stats collector + snapshot, reports, benchmark harness), every CREATE_NEW justified by verified absence in the codebase.

## Tech Stack

Pure JDK for all runtime additions (`ConcurrentHashMap`, `LongAdder`, `InstantSource`, `System.Logger`); JMH (GPL-2.0 WITH Classpath-exception, dev-only) + `me.champeau.jmh` plugin (Apache-2.0); ArchUnit (existing, Apache-2.0) with three new rules. No proprietary, no new external runtime dependency anywhere.

## Constraints Carried

Zero reflection in core | zero external runtime deps in core | hooks observe-only | zero-hook dispatch identical to v1.1.x (JMH-gated) | throwing hook never breaks dispatch | event values = annotation values verbatim | REQUIRED stays compile ERROR | no persistence/dashboards/alerting | binary compatibility for v1.1.x-generated code (minor release).

## Upstream Changes

One: phantom `FlagZen.configure()` corrected to `FlagZen.dispatcher(...)` — record in `design/upstream-changes.md`, journey YAML fixed, feature-delta `## Changed Assumptions` added.

## Component Manifest

`docs/feature/flagzen-hooks/design/component-manifest.yaml` — 4 unbounded-input-domain entries. Note: the nWave manifest validator CLI is not present in this repo; schema conformance checked by eye against the documented anatomy; `canonical-category` assignments flagged for acceptance-designer confirmation in DISTILL.

## Changelog

- 2026-07-16 (flagzen-hooks): DESIGN stage record — decisions D1-D9, architecture delta, reuse analysis, tech stack, upstream correction.
