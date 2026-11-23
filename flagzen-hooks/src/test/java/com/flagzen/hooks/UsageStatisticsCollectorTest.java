package com.flagzen.hooks;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchOutcome;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.time.InstantSource;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.IntStream;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * CONTRACT_SHAPE: bounded-change -- {@link UsageStatisticsCollector#onDispatch} mutates
 * only the collector's own counters; {@link UsageStatisticsCollector#snapshot()} queries
 * are non-mutating.
 */
class UsageStatisticsCollectorTest {

    private static final Instant WINDOW_START = Instant.parse("2026-07-01T00:00:00Z");

    private static DispatchEvent resolved(String featureKey, String variantValue) {
        return new DispatchEvent(featureKey, DispatchOutcome.RESOLVED, variantValue, variantValue);
    }

    @Nested
    @DisplayName("Window start")
    class WindowStart {

        static Stream<Arguments> windowStartCases() {
            Instant beforeDefaultCreated = Instant.now();
            UsageStatisticsCollector systemClockCollector = new UsageStatisticsCollector();
            Instant afterDefaultCreated = Instant.now();
            return Stream.of(
                    arguments("injected InstantSource fixes the window start at construction time",
                            new UsageStatisticsCollector(InstantSource.fixed(WINDOW_START)),
                            WINDOW_START, WINDOW_START),
                    arguments("default constructor uses the system clock",
                            systemClockCollector, beforeDefaultCreated, afterDefaultCreated));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("windowStartCases")
        void windowStartComesFromTheClockAtConstructionTime(
                String caseName, UsageStatisticsCollector collector, Instant lowerBound, Instant upperBound) {
            assertThat(collector.snapshot().windowStart()).isBetween(lowerBound, upperBound);
        }
    }

    @Nested
    @DisplayName("Empty view")
    class EmptyView {

        @Test
        @DisplayName("before any dispatch the snapshot has the window start and no features")
        void emptySnapshotBeforeTraffic() {
            UsageStatisticsCollector collector = new UsageStatisticsCollector(InstantSource.fixed(WINDOW_START));

            UsageSnapshot snapshot = collector.snapshot();

            assertThat(snapshot.windowStart()).isEqualTo(WINDOW_START);
            assertThat(snapshot.features()).isEmpty();
        }
    }

    @Nested
    @DisplayName("Variant keying bound (ADR-028)")
    class VariantKeyingBound {

        static Stream<Arguments> variantKeyingCases() {
            return Stream.of(
                    arguments("a raw value matching no variant never creates a variant key",
                            "checkout-flow",
                            List.of(new DispatchEvent(
                                    "checkout-flow", DispatchOutcome.UNMATCHED_VALUE, null, "TURBO-garbage-value")),
                            Map.of(),
                            Map.of(DispatchOutcome.UNMATCHED_VALUE, 1L)),
                    arguments("a matched dispatch is keyed by the @Variant value, never the raw flag value",
                            "checkout-flow",
                            List.of(new DispatchEvent(
                                    "checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "streamlined-raw-alias")),
                            Map.of("STREAMLINED", 1L),
                            Map.of(DispatchOutcome.RESOLVED, 1L)),
                    arguments("non-matching outcomes accumulate in outcome buckets while variant keys stay bounded",
                            "dark-mode",
                            List.of(
                                    new DispatchEvent("dark-mode", DispatchOutcome.NOOP_FALLBACK, null, "on"),
                                    new DispatchEvent("dark-mode", DispatchOutcome.FLAG_MISSING, null, null),
                                    new DispatchEvent("dark-mode", DispatchOutcome.DEFAULT_VARIANT, null, "off")),
                            Map.of(),
                            Map.of(DispatchOutcome.NOOP_FALLBACK, 1L,
                                    DispatchOutcome.FLAG_MISSING, 1L,
                                    DispatchOutcome.DEFAULT_VARIANT, 1L)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("variantKeyingCases")
        void variantKeysStayBoundedByDeclaredVariants(
                String caseName, String featureKey, List<DispatchEvent> events,
                Map<String, Long> expectedVariantCounts, Map<DispatchOutcome, Long> expectedOutcomeCounts) {
            UsageStatisticsCollector collector = new UsageStatisticsCollector(InstantSource.fixed(WINDOW_START));

            events.forEach(collector::onDispatch);

            UsageSnapshot.FeatureUsage usage = collector.snapshot().features().get(featureKey);
            assertThat(usage.variantCounts()).isEqualTo(expectedVariantCounts);
            assertThat(usage.outcomeCounts()).isEqualTo(expectedOutcomeCounts);
            long expectedTotal = expectedOutcomeCounts.values().stream().mapToLong(Long::longValue).sum();
            assertThat(usage.totalCount()).isEqualTo(expectedTotal);
        }
    }

    @Nested
    @DisplayName("Last-dispatched timestamp")
    class LastDispatched {

        @Test
        @DisplayName("a feature whose first record has not completed is not reported")
        void featureWithoutCompletedRecordIsSkipped() {
            UsageStatisticsCollector collector = new UsageStatisticsCollector(InstantSource.fixed(WINDOW_START));

            collector.registerFeature("checkout-flow");

            assertThat(collector.snapshot().features()).isEmpty();
        }

        @Test
        @DisplayName("a feature recorded at the epoch instant is still reported")
        void featureRecordedAtEpochIsReported() {
            UsageStatisticsCollector collector = new UsageStatisticsCollector(InstantSource.fixed(Instant.EPOCH));

            collector.onDispatch(resolved("checkout-flow", "CLASSIC"));

            assertThat(collector.snapshot().features().get("checkout-flow").lastDispatched())
                    .isEqualTo(Instant.EPOCH);
        }

        @Test
        @DisplayName("reflects the InstantSource reading at the dispatch")
        void lastDispatchedReflectsTheInstantSourceReading() {
            MutableInstantSource clock = new MutableInstantSource(WINDOW_START);
            UsageStatisticsCollector collector = new UsageStatisticsCollector(clock);
            clock.current = WINDOW_START.plusSeconds(60);

            collector.onDispatch(resolved("checkout-flow", "STREAMLINED"));

            assertThat(collector.snapshot().features().get("checkout-flow").lastDispatched())
                    .isEqualTo(WINDOW_START.plusSeconds(60));
        }

        @Test
        @DisplayName("a later dispatch advances the last-dispatched timestamp")
        void laterDispatchAdvancesLastDispatched() {
            MutableInstantSource clock = new MutableInstantSource(WINDOW_START);
            UsageStatisticsCollector collector = new UsageStatisticsCollector(clock);
            clock.current = WINDOW_START.plusSeconds(60);
            collector.onDispatch(resolved("checkout-flow", "STREAMLINED"));
            clock.current = WINDOW_START.plusSeconds(3600);

            collector.onDispatch(resolved("checkout-flow", "CLASSIC"));

            assertThat(collector.snapshot().features().get("checkout-flow").lastDispatched())
                    .isEqualTo(WINDOW_START.plusSeconds(3600));
        }
    }

    @Nested
    @DisplayName("Snapshot immutability")
    class SnapshotImmutability {

        static Stream<Arguments> mutationAttempts() {
            return Stream.of(
                    arguments("features map rejects remove",
                            (Consumer<UsageSnapshot>) snapshot -> snapshot.features().remove("checkout-flow")),
                    arguments("variantCounts map rejects put",
                            (Consumer<UsageSnapshot>) snapshot ->
                                    snapshot.features().get("checkout-flow").variantCounts().put("CLASSIC", 1L)),
                    arguments("outcomeCounts map rejects put",
                            (Consumer<UsageSnapshot>) snapshot ->
                                    snapshot.features().get("checkout-flow").outcomeCounts()
                                            .put(DispatchOutcome.FLAG_MISSING, 1L)));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("mutationAttempts")
        void snapshotIsImmutable(String caseName, Consumer<UsageSnapshot> mutationAttempt) {
            UsageStatisticsCollector collector = new UsageStatisticsCollector(InstantSource.fixed(WINDOW_START));
            collector.onDispatch(resolved("checkout-flow", "STREAMLINED"));
            UsageSnapshot earlier = collector.snapshot();

            assertThatThrownBy(() -> mutationAttempt.accept(earlier))
                    .isInstanceOf(UnsupportedOperationException.class);
        }

        @Test
        void snapshotIsIsolatedFromLaterTraffic() {
            UsageStatisticsCollector collector = new UsageStatisticsCollector(InstantSource.fixed(WINDOW_START));
            collector.onDispatch(resolved("checkout-flow", "STREAMLINED"));
            UsageSnapshot earlier = collector.snapshot();

            collector.onDispatch(resolved("checkout-flow", "STREAMLINED"));
            collector.onDispatch(resolved("payment-retry", "STANDARD"));

            assertThat(earlier.features().get("checkout-flow").variantCounts())
                    .containsExactlyEntriesOf(Map.of("STREAMLINED", 1L));
            assertThat(earlier.features()).doesNotContainKey("payment-retry");
            assertThat(collector.snapshot().features().get("checkout-flow").variantCounts())
                    .containsExactlyEntriesOf(Map.of("STREAMLINED", 2L));
        }
    }

    @Nested
    @DisplayName("Exactness under contention")
    class ExactnessUnderContention {

        @Test
        @DisplayName("8 threads x 1000 dispatches sum to exactly 8000, per variant and in total")
        void countsAreExactUnderConcurrentDispatch() throws Exception {
            int threadCount = 8;
            int dispatchesPerThread = 1000;
            UsageStatisticsCollector collector = new UsageStatisticsCollector(InstantSource.fixed(WINDOW_START));
            CountDownLatch startGate = new CountDownLatch(1);
            ExecutorService executor = Executors.newFixedThreadPool(threadCount);
            try {
                List<Future<Object>> workers = IntStream.range(0, threadCount)
                        .mapToObj(worker -> executor.submit(() -> {
                            startGate.await();
                            for (int i = 0; i < dispatchesPerThread; i++) {
                                collector.onDispatch(resolved("payment-retry", "STANDARD"));
                            }
                            return null;
                        }))
                        .toList();
                startGate.countDown();
                for (Future<?> worker : workers) {
                    worker.get(30, TimeUnit.SECONDS);
                }
            } finally {
                executor.shutdownNow();
            }

            UsageSnapshot.FeatureUsage usage = collector.snapshot().features().get("payment-retry");
            long expectedTotal = (long) threadCount * dispatchesPerThread;
            assertThat(usage.variantCounts()).containsExactlyEntriesOf(Map.of("STANDARD", expectedTotal));
            assertThat(usage.totalCount()).isEqualTo(expectedTotal);
        }
    }

    /** Test clock: {@link InstantSource} whose reading the test moves explicitly. */
    private static final class MutableInstantSource implements InstantSource {

        private volatile Instant current;

        private MutableInstantSource(Instant start) {
            this.current = start;
        }

        @Override
        public Instant instant() {
            return current;
        }
    }
}
