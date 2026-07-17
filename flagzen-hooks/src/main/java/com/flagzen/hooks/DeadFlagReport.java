package com.flagzen.hooks;

import com.flagzen.spi.FeatureMetadata;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.stream.StreamSupport;

/**
 * Evidence-based list of removal candidates: every compiled feature with zero
 * observed dispatches since the observation window began.
 *
 * <p>The report is evidence, not a verdict. It states the observation window start
 * explicitly so a developer can judge a candidate in context -- a seasonal flag with
 * zero dispatches in a short window is deferred, not condemned.
 *
 * <p>Built by the pure function {@link #from(UsageSnapshot, Iterable)}: the same
 * snapshot and inventory always produce an equal report, regardless of inventory
 * iteration order. Candidates are sorted lexicographically by feature key.
 *
 * @param windowStart when the observation window began, taken from the snapshot
 * @param removalCandidates flag keys of compiled features with zero observed
 *        dispatches in the window, sorted lexicographically
 * @see UsageStatisticsCollector
 * @see HotspotRanking
 */
public record DeadFlagReport(Instant windowStart, List<String> removalCandidates) {

    /**
     * Canonical constructor; defensively copies the candidate list.
     *
     * @throws NullPointerException if any argument or candidate is null
     */
    public DeadFlagReport {
        Objects.requireNonNull(windowStart, "windowStart must not be null");
        removalCandidates = List.copyOf(removalCandidates);
    }

    /**
     * Compares the compiled feature inventory against observed usage.
     *
     * <p>A compiled feature is a removal candidate exactly when the snapshot records
     * zero dispatches for its flag key -- either no entry at all, or an entry whose
     * total count is zero. A feature with at least one dispatch in the window is
     * excluded by construction.
     *
     * <p>Pure function: reads its arguments, mutates nothing, and returns an
     * immutable report carrying the snapshot's window start.
     *
     * @param snapshot the observed usage since the window began
     * @param compiledInventory the compiled feature inventory, typically the
     *        generated {@link FeatureMetadata} implementations discovered via
     *        {@link java.util.ServiceLoader}
     * @return the report listing every never-dispatched compiled feature
     * @throws NullPointerException if either argument is null
     */
    public static DeadFlagReport from(UsageSnapshot snapshot,
                                      Iterable<? extends FeatureMetadata<?>> compiledInventory) {
        Objects.requireNonNull(snapshot, "snapshot must not be null");
        Objects.requireNonNull(compiledInventory, "compiledInventory must not be null");
        List<String> candidates = StreamSupport.stream(compiledInventory.spliterator(), false)
                .map(FeatureMetadata::flagKey)
                .filter(featureKey -> hasZeroDispatches(snapshot, featureKey))
                .distinct()
                .sorted()
                .toList();
        return new DeadFlagReport(snapshot.windowStart(), candidates);
    }

    private static boolean hasZeroDispatches(UsageSnapshot snapshot, String featureKey) {
        UsageSnapshot.FeatureUsage usage = snapshot.features().get(featureKey);
        return usage == null || usage.totalCount() == 0;
    }
}
