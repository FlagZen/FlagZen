package com.flagzen.hooks;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Features ranked by dispatch volume, hottest first, with the per-variant
 * distribution of each feature -- the answer to "which flags matter most?".
 *
 * <p>Built by the pure function {@link #from(UsageSnapshot)}: every number in the
 * ranking is <em>derived</em> from the snapshot, never re-counted, so the ranking
 * agrees with the snapshot by construction -- one source of truth.
 *
 * <p>Ordering is deterministic: entries are sorted by {@linkplain Entry#totalCount()
 * total dispatch count} descending; features with equal counts are ordered
 * lexicographically by feature key, ascending. Equal snapshots therefore always
 * yield equal rankings.
 *
 * @param entries the ranked features, hottest first; empty when the snapshot
 *        recorded no dispatches
 * @see UsageStatisticsCollector
 * @see DeadFlagReport
 */
public record HotspotRanking(List<Entry> entries) {

    private static final Comparator<Entry> HOTTEST_FIRST =
            Comparator.comparingLong(Entry::totalCount).reversed()
                    .thenComparing(Entry::featureKey);

    /**
     * Canonical constructor; defensively copies the entry list.
     *
     * @throws NullPointerException if the list or any entry is null
     */
    public HotspotRanking {
        entries = List.copyOf(entries);
    }

    /**
     * One feature's position in the ranking.
     *
     * @param featureKey the verbatim {@code @Feature} flag key
     * @param totalCount total dispatches observed for this feature across all
     *        outcomes, equal to the snapshot's
     *        {@link UsageSnapshot.FeatureUsage#totalCount()}
     * @param variantCounts dispatch count per matched {@code @Variant} value, equal
     *        to the snapshot's {@link UsageSnapshot.FeatureUsage#variantCounts()};
     *        dispatches that matched no variant contribute to {@code totalCount} only
     */
    public record Entry(String featureKey, long totalCount, Map<String, Long> variantCounts) {

        /**
         * Canonical constructor; defensively copies the variant-count map.
         *
         * @throws NullPointerException if any argument, key, or value is null
         */
        public Entry {
            Objects.requireNonNull(featureKey, "featureKey must not be null");
            variantCounts = Map.copyOf(variantCounts);
        }
    }

    /**
     * Ranks every feature in the snapshot by dispatch volume.
     *
     * <p>Pure function: reads the snapshot, mutates nothing, and returns an
     * immutable ranking. Each entry carries the snapshot's total count and
     * per-variant counts for its feature unchanged.
     *
     * @param snapshot the observed usage to rank
     * @return the ranking, hottest feature first; ties broken lexicographically
     *         by feature key
     * @throws NullPointerException if the snapshot is null
     */
    public static HotspotRanking from(UsageSnapshot snapshot) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        List<Entry> ranked = snapshot.features().entrySet().stream()
                .map(feature -> new Entry(
                        feature.getKey(),
                        feature.getValue().totalCount(),
                        feature.getValue().variantCounts()))
                .sorted(HOTTEST_FIRST)
                .toList();
        return new HotspotRanking(ranked);
    }
}
