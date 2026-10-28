# Evolution: flagzen-hooks

Date: 2026-10-28

## Purpose
    M8: make every flag dispatch observable without slowing the hot path or letting observers break the application. A DispatchHook SPI in flagzen-core emits one event per dispatch from every proxy shape, hook failures are isolated, and a new flagzen-hooks module turns the events into usage statistics, a dead-flag report and a hotspot ranking. A compile-time warning flags Variant enum values that no @Variant implements.

## Key decisions
-     Hooks are an SPI in flagzen-core, emitted from the generated proxy through the single createProxy construction route (ADR-024); FeatureMetadata evolves by default methods only so 1.1.x-generated metadata keeps linking (ADR-025).
-     One event per dispatch with an explicit outcome taxonomy covering matches, fallbacks and mismatches (ADR-026).
-     A throwing hook never breaks dispatch: failures go to a HookFailureHandler; a VirtualMachineError from the handler itself is rethrown (ADR-027, amended 2026-10-27 by Attila).
-     Statistics live in a separate flagzen-hooks module with an explicit memory model (ADR-028); the unused-variant warning is a compile-time [flagzen] warning with per-feature and build-wide suppression (ADR-029).
-     KPI-2 hook-free dispatch cost: the measured +0.3 to 0.4 ns/op (about +9 percent on a 3.7 ns map dispatch) is accepted as the verdict (Attila, 2026-10-27); the provisional 50 ns hook-present budget stays informational (ADR-030).

## Delivered work
-     Seven slices on feature/flagzen-hooks (July 2026): hook SPI and proxy emission, failure isolation, outcome events from every proxy shape, usage statistics collector, dead-flag report, hotspot ranking, unused-variant compile warning.
-     Feature-end cycle: whole-feature refactor, hostile EXAMINE on both critical charters, three-lens deep review with every finding remediated (stale-metadata diagnostic, Spring hook injection, ArchUnit suite, boolean emission test, audit-pin acceptance tests).
-     October 2026: VirtualMachineError rethrow from the failure handler (ADR-027 amendment), hooks documentation (module README, how-to, reference pages, example package), and a correction of a nonexistent FeatureDispatcher API in sixteen docs pages.
-     Merged with M11 into the 2.0.0 release branch.

## Verification results
-     July feature end: acceptance 318 passed, 0 failed, 27 skipped (31 scenarios, none pending); regression ladder 7/7; PITest core 85 percent, hooks 100 percent; doc coherence PASS.
-     Per slice: charter EXAMINE PASS x7 and independent review APPROVED x7.
-     2026-10-28, merged 2.0.0 branch: 801 tests, 0 failed, 27 skipped; PITest hooks 100 percent.
-     The legacy DES FeatureEnd certification and nw-finalize never ran: in July they were blocked by an nWave wheel-packaging defect, and the current DES replaces that ceremony with this evolution document.

## Problems
Applicability: applicable
Reason:     Process problems surfaced during delivery and are worth carrying forward.
-     A designed seam with no slice home (Spring hook injection) was silently dropped until the feature-end deep review caught it.
-     Docs claimed a FeatureDispatcher factory API that never existed; it survived into published 1.1 docs until 2026-10-27.
-     The legacy DES feature-end ceremony could not run because of an nWave packaging defect.

## Lessons
Applicability: applicable
Reason:     These change how the next feature is planned and verified.
-     Give every design decision a slice that owns it, and check that mapping before delivery; an unowned decision drops silently.
-     Run a whole-feature review after the per-slice reviews; it finds interactions slices cannot see.
-     Verify documented APIs against the code, not against design text.

## Durable artifacts
- [feature delta](docs/feature/flagzen-hooks/feature-delta.md)
- [ADR-024 dispatch hook SPI](docs/adrs/ADR-024-dispatch-hook-spi-and-proxy-emission.md)
- [ADR-025 FeatureMetadata evolution](docs/adrs/ADR-025-featuremetadata-spi-evolution.md)
- [ADR-026 dispatch event taxonomy](docs/adrs/ADR-026-dispatch-event-taxonomy.md)
- [ADR-027 hook failure isolation](docs/adrs/ADR-027-hook-failure-isolation.md)
- [ADR-028 hooks module and memory model](docs/adrs/ADR-028-hooks-module-and-statistics-memory-model.md)
- [ADR-029 unused-variant warning](docs/adrs/ADR-029-unused-variant-warning-strategy.md)
- [ADR-030 JMH guardrail](docs/adrs/ADR-030-jmh-guardrail-methodology.md)
- [hooks how-to](docs/site/how-to/hooks.md)
- [July session log](AUTONOMOUS-SESSION-2026-07-16.md)
