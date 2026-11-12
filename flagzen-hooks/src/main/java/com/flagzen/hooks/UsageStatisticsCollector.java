package com.flagzen.hooks;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;

import java.time.Instant;
import java.time.InstantSource;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.LongAdder;

/**
 * A {@link DispatchHook} that aggregates per-feature and per-variant dispatch counts,
 * last-dispatched timestamps, and the observation-window start, queryable on demand
 * through {@link #snapshot()}.
 *
 * <p>Register it like any hook: {@code FlagZen.dispatcher(c -> c.provider(p).hook(collector))}.
 *
 * <p><strong>Memory model</strong> (ADR-028): per-variant counters are keyed only by
 * matched {@code @Variant} values -- never by the unbounded-cardinality raw provider
 * value -- so memory is O(features x declared variants) regardless of what providers
 * return. Counts use {@link LongAdder} striping and are exact under concurrent
 * dispatch; the last-dispatched timestamp is racy last-write-wins, which is acceptable
 * for "last seen".
 *
 * <p>Querying never mutates counters; each query materializes a new immutable
 * {@link UsageSnapshot}.
 *
 * @see DeadFlagReport
 * @see HotspotRanking
 */
public final class UsageStatisticsCollector implements DispatchHook {

    private final ConcurrentHashMap<String, FeatureStats> statsByFeature = new ConcurrentHashMap<>();
    private final InstantSource instantSource;
    private final Instant windowStart;

    /**
     * Creates a collector observing from now, using the system clock.
     */
    public UsageStatisticsCollector() {
        this(InstantSource.system());
    }

    /**
     * Creates a collector observing from the given source's current instant.
     *
     * @param instantSource the clock supplying the window start and last-dispatched
     *        timestamps; must not be null
     * @throws NullPointerException if the instant source is null
     */
    public UsageStatisticsCollector(InstantSource instantSource) {
        this.instantSource = Objects.requireNonNull(instantSource, "instantSource must not be null");
        this.windowStart = instantSource.instant();
    }

    /**
     * Records one dispatch: increments the matched variant's counter (if any variant
     * matched), the outcome bucket, and the feature's last-dispatched timestamp.
     *
     * @param event the dispatch event
     */
    @Override
    public void onDispatch(DispatchEvent event) {
        featureStats(event.featureKey()).record(event, instantSource.millis());
    }

    /**
     * Creates the feature's entry without recording a dispatch: exactly the state a concurrent
     * {@link #snapshot()} can observe between entry creation and the first completed record.
     * Package-private seam so tests can reach that state deterministically.
     */
    void registerFeature(String featureKey) {
        featureStats(featureKey);
    }

    /**
     * Materializes an immutable view of everything observed since the window began.
     *
     * @return the current usage snapshot; empty (but carrying the window start) if no
     *         dispatch has occurred. A feature whose first dispatch is still being recorded
     *         is left out until that record completes
     */
    public UsageSnapshot snapshot() {
        Map<String, UsageSnapshot.FeatureUsage> features = new HashMap<>();
        statsByFeature.forEach((featureKey, stats) -> {
            if (stats.hasRecorded()) {
                features.put(featureKey, stats.toUsage());
            }
        });
        return new UsageSnapshot(windowStart, features);
    }

    /**
     * Hot-path lookup: plain {@code get} keeps the steady-state hit lock-free;
     * {@code computeIfAbsent} (which may lock the bin) runs only on first sight of a feature.
     */
    private FeatureStats featureStats(String featureKey) {
        FeatureStats stats = statsByFeature.get(featureKey);
        if (stats != null) {
            return stats;
        }
        return statsByFeature.computeIfAbsent(featureKey, key -> new FeatureStats());
    }

    /** Mutable per-feature aggregation state (ADR-028 memory model). */
    private static final class FeatureStats {

        private final ConcurrentHashMap<String, LongAdder> variantCounts = new ConcurrentHashMap<>();
        private final LongAdder[] outcomeCounts;
        private volatile long lastDispatchedMillis;
        /** Set last in {@link #record}: an entry created but not yet recorded must not be reported. */
        private volatile boolean recorded;

        private FeatureStats() {
            DispatchOutcome[] outcomes = DispatchOutcome.values();
            outcomeCounts = new LongAdder[outcomes.length];
            for (int i = 0; i < outcomeCounts.length; i++) {
                outcomeCounts[i] = new LongAdder();
            }
        }

        private void record(DispatchEvent event, long dispatchedAtMillis) {
            String variantValue = event.variantValue();
            if (variantValue != null) {
                variantCounter(variantValue).increment();
            }
            outcomeCounts[event.outcome().ordinal()].increment();
            lastDispatchedMillis = dispatchedAtMillis;
            recorded = true;
        }

        private boolean hasRecorded() {
            return recorded;
        }

        /** Same hot-path idiom as {@code featureStats}: lock-free hit, computeIfAbsent only on miss. */
        private LongAdder variantCounter(String variantValue) {
            LongAdder counter = variantCounts.get(variantValue);
            if (counter != null) {
                return counter;
            }
            return variantCounts.computeIfAbsent(variantValue, value -> new LongAdder());
        }

        private UsageSnapshot.FeatureUsage toUsage() {
            Map<String, Long> variants = new HashMap<>();
            variantCounts.forEach((variantValue, count) -> variants.put(variantValue, count.sum()));
            Map<DispatchOutcome, Long> outcomes = new EnumMap<>(DispatchOutcome.class);
            for (DispatchOutcome outcome : DispatchOutcome.values()) {
                long count = outcomeCounts[outcome.ordinal()].sum();
                if (count > 0) {
                    outcomes.put(outcome, count);
                }
            }
            return new UsageSnapshot.FeatureUsage(variants, outcomes, Instant.ofEpochMilli(lastDispatchedMillis));
        }
    }
}
