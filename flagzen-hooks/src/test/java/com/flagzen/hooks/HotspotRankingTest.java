package com.flagzen.hooks;

import com.flagzen.spi.DispatchOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * CONTRACT_SHAPE: pure-function -- {@link HotspotRanking#from} reads the snapshot,
 * mutates nothing, and equal snapshots yield equal rankings.
 */
class HotspotRankingTest {

    private static final Instant WINDOW_START = Instant.parse("2026-06-01T00:00:00Z");

    @Nested
    @DisplayName("Ranking order: dispatch volume descending, lexicographic tie-break")
    class RankingOrder {

        static Stream<Arguments> orderingCases() {
            return Stream.of(
                    arguments("distinct volumes rank descending",
                            Map.of("checkout-flow", 1200L, "payment-retry", 800L, "dark-mode", 40L),
                            List.of("checkout-flow", "payment-retry", "dark-mode")),
                    arguments("equal volumes tie-break lexicographically by feature key",
                            Map.of("payment-retry", 100L, "checkout-flow", 100L, "dark-mode", 100L),
                            List.of("checkout-flow", "dark-mode", "payment-retry")),
                    arguments("a tie block sits between higher and lower volumes",
                            Map.of("dark-mode", 40L, "payment-retry", 800L, "checkout-flow", 800L,
                                    "onboarding-tour", 1200L),
                            List.of("onboarding-tour", "checkout-flow", "payment-retry", "dark-mode")));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("orderingCases")
        void entriesAreOrderedByVolumeThenFeatureKey(
                String caseName, Map<String, Long> totalsByFeature, List<String> expectedOrder) {
            HotspotRanking ranking = HotspotRanking.from(snapshotOfTotals(totalsByFeature));

            assertThat(ranking.entries())
                    .extracting(HotspotRanking.Entry::featureKey)
                    .containsExactlyElementsOf(expectedOrder);
        }

        @Test
        @DisplayName("order is deterministic regardless of snapshot map iteration order")
        void orderIsIndependentOfSnapshotIterationOrder() {
            Map<String, UsageSnapshot.FeatureUsage> insertionOrdered = new LinkedHashMap<>();
            insertionOrdered.put("payment-retry", resolvedUsage(100));
            insertionOrdered.put("dark-mode", resolvedUsage(100));
            insertionOrdered.put("checkout-flow", resolvedUsage(100));
            Map<String, UsageSnapshot.FeatureUsage> reverseOrdered = new LinkedHashMap<>();
            reverseOrdered.put("checkout-flow", resolvedUsage(100));
            reverseOrdered.put("dark-mode", resolvedUsage(100));
            reverseOrdered.put("payment-retry", resolvedUsage(100));

            HotspotRanking ranking = HotspotRanking.from(new UsageSnapshot(WINDOW_START, insertionOrdered));

            assertThat(ranking)
                    .isEqualTo(HotspotRanking.from(new UsageSnapshot(WINDOW_START, reverseOrdered)));
            assertThat(ranking.entries())
                    .extracting(HotspotRanking.Entry::featureKey)
                    .containsExactly("checkout-flow", "dark-mode", "payment-retry");
        }
    }

    @Nested
    @DisplayName("Distribution fidelity: every number derives from the snapshot")
    class DistributionFidelity {

        @Test
        @DisplayName("entry carries the snapshot's variant counts and total count unchanged")
        void entryEqualsTheSnapshotValues() {
            Map<String, Long> checkoutVariants = Map.of("STREAMLINED", 1080L, "CLASSIC", 120L);
            UsageSnapshot snapshot = new UsageSnapshot(WINDOW_START, Map.of(
                    "checkout-flow", new UsageSnapshot.FeatureUsage(
                            checkoutVariants, Map.of(DispatchOutcome.RESOLVED, 1200L), WINDOW_START)));

            HotspotRanking.Entry entry = HotspotRanking.from(snapshot).entries().get(0);

            assertThat(entry.featureKey()).isEqualTo("checkout-flow");
            assertThat(entry.totalCount()).isEqualTo(1200L);
            assertThat(entry.variantCounts()).isEqualTo(checkoutVariants);
        }

        @Test
        @DisplayName("non-variant outcomes count toward volume without inventing variant entries")
        void totalCountIncludesNonVariantOutcomes() {
            UsageSnapshot snapshot = new UsageSnapshot(WINDOW_START, Map.of(
                    "dark-mode", new UsageSnapshot.FeatureUsage(
                            Map.of("ENABLED", 30L),
                            Map.of(DispatchOutcome.RESOLVED, 30L, DispatchOutcome.NOOP_FALLBACK, 10L),
                            WINDOW_START)));

            HotspotRanking.Entry entry = HotspotRanking.from(snapshot).entries().get(0);

            assertThat(entry.totalCount()).isEqualTo(40L);
            assertThat(entry.variantCounts()).isEqualTo(Map.of("ENABLED", 30L));
        }
    }

    @Test
    @DisplayName("an empty snapshot yields an empty ranking, not an error")
    void emptySnapshotYieldsEmptyRanking() {
        HotspotRanking ranking = HotspotRanking.from(new UsageSnapshot(WINDOW_START, Map.of()));

        assertThat(ranking.entries()).isEmpty();
    }

    @Test
    @DisplayName("pure function: equal snapshots yield equal rankings, snapshot left untouched")
    void pureFunctionYieldsEqualRankingsForEqualSnapshots() {
        UsageSnapshot snapshot = snapshotOfTotals(Map.of("checkout-flow", 1200L, "payment-retry", 800L));
        UsageSnapshot equalSnapshot = snapshotOfTotals(Map.of("payment-retry", 800L, "checkout-flow", 1200L));

        HotspotRanking ranking = HotspotRanking.from(snapshot);

        assertThat(ranking).isEqualTo(HotspotRanking.from(snapshot));
        assertThat(ranking).isEqualTo(HotspotRanking.from(equalSnapshot));
        assertThat(snapshot).isEqualTo(equalSnapshot);
    }

    private static UsageSnapshot snapshotOfTotals(Map<String, Long> totalsByFeature) {
        Map<String, UsageSnapshot.FeatureUsage> features = new LinkedHashMap<>();
        totalsByFeature.forEach((featureKey, total) -> features.put(featureKey, resolvedUsage(total)));
        return new UsageSnapshot(WINDOW_START, features);
    }

    private static UsageSnapshot.FeatureUsage resolvedUsage(long resolvedDispatches) {
        return new UsageSnapshot.FeatureUsage(
                Map.of(), Map.of(DispatchOutcome.RESOLVED, resolvedDispatches), WINDOW_START);
    }
}
