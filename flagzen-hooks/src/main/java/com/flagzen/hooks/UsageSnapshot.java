package com.flagzen.hooks;

import com.flagzen.spi.DispatchOutcome;

import java.time.Instant;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable point-in-time view of the flag usage observed by a
 * {@link UsageStatisticsCollector}.
 *
 * <p>A snapshot is materialized per query: counters are summed and maps are copied
 * when {@link UsageStatisticsCollector#snapshot()} is called, so a snapshot never
 * changes after it is returned, regardless of ongoing dispatch traffic.
 *
 * <p>An empty snapshot ({@code features()} has no entries) with a window start is
 * the valid answer before any dispatch has occurred.
 *
 * @param windowStart when the observation window began (collector construction time)
 * @param features per-feature usage, keyed by the verbatim {@code @Feature} flag key;
 *        contains only features observed at least once
 * @see DeadFlagReport
 * @see HotspotRanking
 */
public record UsageSnapshot(Instant windowStart, Map<String, FeatureUsage> features) {

    /**
     * Canonical constructor; defensively copies the feature map.
     *
     * @throws NullPointerException if any argument, key, or value is null
     */
    public UsageSnapshot {
        Objects.requireNonNull(windowStart, "windowStart must not be null");
        features = Map.copyOf(features);
    }

    /**
     * Usage observed for a single feature within the observation window.
     *
     * <p>Variant counts are keyed only by matched {@code @Variant} values -- never by
     * raw provider values -- so the key universe is bounded by the feature's declared
     * variants. Dispatches that match no variant (fallbacks, unmatched or missing flag
     * values) appear in {@code outcomeCounts} only.
     *
     * @param variantCounts dispatch count per matched {@code @Variant} value
     * @param outcomeCounts dispatch count per {@link DispatchOutcome}; contains only
     *        outcomes observed at least once
     * @param lastDispatched when this feature was last dispatched
     */
    public record FeatureUsage(Map<String, Long> variantCounts,
                               Map<DispatchOutcome, Long> outcomeCounts,
                               Instant lastDispatched) {

        /**
         * Canonical constructor; defensively copies both count maps.
         *
         * @throws NullPointerException if any argument, key, or value is null
         */
        public FeatureUsage {
            variantCounts = Map.copyOf(variantCounts);
            outcomeCounts = Map.copyOf(outcomeCounts);
            Objects.requireNonNull(lastDispatched, "lastDispatched must not be null");
        }

        /**
         * Total number of dispatches observed for this feature, across all outcomes.
         *
         * @return the sum of all outcome counts
         */
        public long totalCount() {
            long total = 0;
            for (long outcomeCount : outcomeCounts.values()) {
                total += outcomeCount;
            }
            return total;
        }
    }
}
