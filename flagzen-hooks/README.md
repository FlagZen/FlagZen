# flagzen-hooks

[![Javadoc](https://javadoc.io/badge2/com.flagzen/flagzen-hooks/javadoc.svg)](https://javadoc.io/doc/com.flagzen/flagzen-hooks)

Usage statistics, dead-flag detection, and hotspot ranking for FlagZen, built on the `DispatchHook` SPI.

The hook SPI itself (`DispatchHook`, `DispatchEvent`, `DispatchOutcome`, `HookFailureHandler`) lives in [flagzen-core](../flagzen-core/README.md), package `com.flagzen.spi`. This module adds the ready-made consumers: a `UsageStatisticsCollector` hook that counts dispatches, plus two pure functions that turn its snapshot into a removal-candidate list and a ranking. Pure JDK, no external dependencies.

## Installation

```gradle
dependencies {
    implementation("com.flagzen:flagzen-hooks:2.0.0")
}
```

`flagzen-core` is included transitively. Requires Java 17+. You only need this module for the statistics, dead-flag, and hotspot types. Writing your own `DispatchHook` needs `flagzen-core` alone.

## Usage

```java
UsageStatisticsCollector collector = new UsageStatisticsCollector();
FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c
        .provider(provider)
        .hook(collector));

// ... the application runs, proxies dispatch ...

UsageSnapshot snapshot = collector.snapshot();
```

Generated metadata must come from FlagZen 2.0.0 or later (recompile with the 2.0.0 annotation processor). Older generated classes emit no events, and the dispatcher logs one warning per stale feature when hooks are registered (ADR-025).

### Per-feature and per-variant counts

```java
UsageSnapshot.FeatureUsage usage = snapshot.features().get("search-ranking");

usage.totalCount();       // 3
usage.variantCounts();    // {BM25=2, SEMANTIC=1}
usage.outcomeCounts();    // {RESOLVED=3}
usage.lastDispatched();   // Instant of the most recent dispatch
snapshot.windowStart();   // when the collector was constructed
```

`variantCounts` is keyed by matched `@Variant` values only. Dispatches that match no variant (fallbacks, unmatched or missing flag values) appear in `outcomeCounts` only.

### Dead flags

```java
List<FeatureMetadata<?>> inventory = new ArrayList<>();
for (FeatureMetadata<?> metadata : ServiceLoader.load(FeatureMetadata.class)) {
    inventory.add(metadata);
}

DeadFlagReport report = DeadFlagReport.from(snapshot, inventory);
report.removalCandidates();  // ["legacy-export"], sorted by feature key
report.windowStart();        // judge the evidence against this
```

The report is evidence, not a verdict. A seasonal flag with zero dispatches in a short window is a candidate to defer, not to delete.

### Hotspots

```java
HotspotRanking ranking = HotspotRanking.from(snapshot);

for (HotspotRanking.Entry entry : ranking.entries()) {
    System.out.println(entry.featureKey() + " " + entry.totalCount() + " " + entry.variantCounts());
}
```

Entries are sorted by total count, highest first. Equal counts sort by feature key, ascending.

## Guarantees

| Property | Behavior |
| --- | --- |
| Memory | Bounded by features times declared variants. The raw provider value is never a map key (ADR-028). |
| Concurrency | Counts are exact under concurrent dispatch (`LongAdder`). `lastDispatched` is last-write-wins. |
| Snapshots | Immutable. A snapshot never changes after `snapshot()` returns. |
| Reports | `DeadFlagReport.from` and `HotspotRanking.from` are pure functions of their arguments. |
| Hook order | Hooks run synchronously on the dispatching thread, in registration order. |
| Hook failures | A throwing hook never breaks dispatch. Failures go to the `HookFailureHandler` (ADR-027). |

## Limitations

- **In-memory only**: counts live in the JVM and reset on restart. Persist or ship snapshots yourself. There is no built-in exporter.
- **Cumulative counters**: the collector has no reset. To measure a period, subtract two snapshots.
- **Per-instance**: each collector observes only the dispatcher(s) it is registered on. A fleet-wide view needs your own aggregation.
- **Provider errors are not events**: exceptions thrown by a `FlagProvider` surface as before and produce no `DispatchEvent` (ADR-026).

## API Overview

| Type | Description |
| --- | --- |
| `UsageStatisticsCollector` | `DispatchHook` that aggregates counts and last-dispatched timestamps; query with `snapshot()` |
| `UsageSnapshot` | Immutable point-in-time view of per-feature usage and the window start |
| `UsageSnapshot.FeatureUsage` | Variant counts, outcome counts, last-dispatched time, and `totalCount()` for one feature |
| `DeadFlagReport` | Compiled features with zero observed dispatches, sorted by key, with the window start |
| `HotspotRanking` | Features ranked by dispatch volume, with per-variant counts |

## See Also

- [flagzen-core](../flagzen-core/README.md) -- hook SPI (`DispatchHook`, `HookFailureHandler`) and `FlagZen.dispatcher`
- [flagzen-spring](../flagzen-spring/README.md) -- `DispatchHook` beans are registered automatically
- [How-to: Observe and Analyze Flag Usage with Hooks](../docs/site/how-to/hooks.md)
- [Example: hooks](../flagzen-examples/src/main/java/com/flagzen/examples/hooks)
- [ADR-026: Dispatch event taxonomy](../docs/adrs/ADR-026-dispatch-event-taxonomy.md)
- [ADR-027: Hook failure isolation](../docs/adrs/ADR-027-hook-failure-isolation.md)
- [ADR-028: flagzen-hooks module and memory model](../docs/adrs/ADR-028-hooks-module-and-statistics-memory-model.md)
- [ADR-029: Unused-variant warning scope](../docs/adrs/ADR-029-unused-variant-warning-strategy.md)
