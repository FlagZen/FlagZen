package com.flagzen.examples;

import com.flagzen.FlagZen;
import com.flagzen.examples.hooks.DispatchLogHook;
import com.flagzen.examples.hooks.SearchRanking;
import com.flagzen.examples.hooks.UsageExporter;
import com.flagzen.hooks.DeadFlagReport;
import com.flagzen.hooks.HotspotRanking;
import com.flagzen.hooks.UsageSnapshot;
import com.flagzen.hooks.UsageStatisticsCollector;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FeatureMetadata;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HooksExampleTest {

    @Test
    void hooksObserveEveryDispatchInRegistrationOrder() {
        var provider = new InMemoryFlagProvider();
        provider.set("search-ranking", "SEMANTIC");
        List<String> log = new ArrayList<>();

        var dispatcher = FlagZen.dispatcher(c -> c
                .provider(provider)
                .hook(new DispatchLogHook(line -> log.add("first " + line)))
                .hook(new DispatchLogHook(line -> log.add("second " + line))));

        String ranked = dispatcher.resolve(SearchRanking.class).rank("flags");

        assertThat(ranked).isEqualTo("semantic:flags");
        assertThat(log).containsExactly(
                "first flagzen dispatch feature=search-ranking outcome=RESOLVED variant=SEMANTIC",
                "second flagzen dispatch feature=search-ranking outcome=RESOLVED variant=SEMANTIC");
    }

    @Test
    void unmatchedValueIsObservedBeforeTheExceptionReachesTheCaller() {
        var provider = new InMemoryFlagProvider();
        provider.set("search-ranking", "UNKNOWN");
        List<DispatchEvent> events = new ArrayList<>();

        var dispatcher = FlagZen.dispatcher(c -> c.provider(provider).hook(events::add));
        SearchRanking ranking = dispatcher.resolve(SearchRanking.class);

        assertThatThrownBy(() -> ranking.rank("flags")).isInstanceOf(RuntimeException.class);
        assertThat(events).singleElement().satisfies(event -> {
            assertThat(event.outcome()).isEqualTo(DispatchOutcome.UNMATCHED_VALUE);
            assertThat(event.variantValue()).isNull();
            assertThat(event.rawFlagValue()).isEqualTo("UNKNOWN");
        });
    }

    @Test
    void aThrowingHookNeverBreaksDispatchAndTheFailureIsReported() {
        var provider = new InMemoryFlagProvider();
        provider.set("search-ranking", "BM25");
        DispatchHook broken = event -> {
            throw new IllegalStateException("metrics backend down");
        };
        List<String> failures = new ArrayList<>();
        List<String> healthyLog = new ArrayList<>();

        var dispatcher = FlagZen.dispatcher(c -> c
                .provider(provider)
                .hook(broken)
                .hook(new DispatchLogHook(healthyLog::add))
                .hookFailureHandler((hook, event, failure) ->
                        failures.add(event.featureKey() + ": " + failure.getMessage())));

        String ranked = dispatcher.resolve(SearchRanking.class).rank("flags");

        assertThat(ranked).isEqualTo("bm25:flags");
        assertThat(healthyLog).hasSize(1);
        assertThat(failures).containsExactly("search-ranking: metrics backend down");
    }

    private static final Instant WINDOW_START = Instant.parse("2026-10-27T08:00:00Z");

    private static UsageSnapshot snapshotAfterThreeDispatches() {
        var provider = new InMemoryFlagProvider();
        provider.set("search-ranking", "BM25");
        var collector = new UsageStatisticsCollector(Clock.fixed(WINDOW_START, ZoneOffset.UTC));
        var dispatcher = FlagZen.dispatcher(c -> c.provider(provider).hook(collector));
        SearchRanking ranking = dispatcher.resolve(SearchRanking.class);

        ranking.rank("a");
        ranking.rank("b");
        provider.set("search-ranking", "SEMANTIC");
        ranking.rank("c");

        return collector.snapshot();
    }

    @Test
    void collectorReportsUsageOfTheDispatchedVariants() {
        UsageSnapshot snapshot = snapshotAfterThreeDispatches();

        UsageSnapshot.FeatureUsage usage = snapshot.features().get("search-ranking");
        assertThat(snapshot.windowStart()).isEqualTo(WINDOW_START);
        assertThat(usage.totalCount()).isEqualTo(3);
        assertThat(usage.variantCounts()).containsEntry("BM25", 2L).containsEntry("SEMANTIC", 1L);
        assertThat(usage.outcomeCounts()).containsEntry(DispatchOutcome.RESOLVED, 3L);
    }

    @Test
    void hotspotRankingListsTheDispatchedFeature() {
        UsageSnapshot snapshot = snapshotAfterThreeDispatches();

        HotspotRanking hotspots = HotspotRanking.from(snapshot);

        assertThat(hotspots.entries()).extracting(HotspotRanking.Entry::featureKey)
                .containsExactly("search-ranking");
    }

    @Test
    void deadFlagReportNamesTheFeatureThatWasNeverDispatched() {
        UsageSnapshot snapshot = snapshotAfterThreeDispatches();

        DeadFlagReport report = DeadFlagReport.from(snapshot, hooksExampleInventory());

        assertThat(report.windowStart()).isEqualTo(WINDOW_START);
        assertThat(report.removalCandidates()).containsExactly("legacy-export");
    }

    @Test
    void exportsASnapshotAsPrometheusLines() {
        var provider = new InMemoryFlagProvider();
        provider.set("search-ranking", "BM25");
        var collector = new UsageStatisticsCollector();
        var dispatcher = FlagZen.dispatcher(c -> c.provider(provider).hook(collector));
        SearchRanking ranking = dispatcher.resolve(SearchRanking.class);
        ranking.rank("a");
        ranking.rank("b");

        assertThat(UsageExporter.toPrometheusLines(collector.snapshot())).containsExactly(
                "flagzen_variant_dispatch_total{feature=\"search-ranking\",variant=\"BM25\"} 2",
                "flagzen_outcome_dispatch_total{feature=\"search-ranking\",outcome=\"RESOLVED\"} 2");
    }

    /**
     * The compiled inventory is every {@code FeatureMetadata} on the classpath. The
     * examples module compiles many features, so this test narrows it to its own package.
     */
    private static List<FeatureMetadata<?>> hooksExampleInventory() {
        List<FeatureMetadata<?>> inventory = new ArrayList<>();
        for (FeatureMetadata<?> metadata : ServiceLoader.load(FeatureMetadata.class)) {
            if (metadata.featureType().getPackageName().equals("com.flagzen.examples.hooks")) {
                inventory.add(metadata);
            }
        }
        return inventory;
    }
}
