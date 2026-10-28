package com.flagzen.hooks;

import com.flagzen.FallbackStrategy;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * CONTRACT_SHAPE: pure-function -- {@link DeadFlagReport#from} reads the snapshot and
 * inventory, mutates nothing, and equal inputs yield equal reports.
 */
class DeadFlagReportTest {

    private static final Instant WINDOW_START = Instant.parse("2026-06-01T00:00:00Z");

    @Nested
    @DisplayName("Candidate boundary: zero vs at-least-one dispatch")
    class CandidateBoundary {

        static Stream<Arguments> candidacyCases() {
            return Stream.of(
                    arguments("compiled feature with no snapshot entry is a candidate",
                            snapshot(Map.of()), true),
                    arguments("compiled feature with a zero-total snapshot entry is a candidate",
                            snapshot(Map.of("legacy-invoice-format", usage(0))), true),
                    arguments("one dispatch in the window excludes the feature",
                            snapshot(Map.of("legacy-invoice-format", usage(1))), false));
        }

        @ParameterizedTest(name = "{0}")
        @MethodSource("candidacyCases")
        void candidacyIsDecidedByZeroDispatchesInTheWindow(
                String caseName, UsageSnapshot snapshot, boolean expectedCandidate) {
            DeadFlagReport report = DeadFlagReport.from(
                    snapshot, List.of(compiledFeature("legacy-invoice-format")));

            assertThat(report.removalCandidates().contains("legacy-invoice-format"))
                    .isEqualTo(expectedCandidate);
        }
    }

    @Test
    @DisplayName("report carries the snapshot's window start")
    void windowStartPropagatesFromTheSnapshot() {
        DeadFlagReport report = DeadFlagReport.from(
                snapshot(Map.of()), List.of(compiledFeature("legacy-invoice-format")));

        assertThat(report.windowStart()).isEqualTo(WINDOW_START);
    }

    @Test
    @DisplayName("same inputs yield equal reports, independent of inventory order")
    void pureFunctionYieldsEqualReportsForEqualInputs() {
        UsageSnapshot snapshot = snapshot(Map.of("checkout-flow", usage(1200)));
        List<FeatureMetadata<?>> inventory =
                List.of(compiledFeature("legacy-invoice-format"), compiledFeature("year-end-statements"),
                        compiledFeature("checkout-flow"));
        List<FeatureMetadata<?>> reversedInventory =
                List.of(compiledFeature("checkout-flow"), compiledFeature("year-end-statements"),
                        compiledFeature("legacy-invoice-format"));

        DeadFlagReport report = DeadFlagReport.from(snapshot, inventory);

        assertThat(report).isEqualTo(DeadFlagReport.from(snapshot, inventory));
        assertThat(report).isEqualTo(DeadFlagReport.from(snapshot, reversedInventory));
        assertThat(report.removalCandidates())
                .containsExactly("legacy-invoice-format", "year-end-statements");
    }

    private static UsageSnapshot snapshot(Map<String, UsageSnapshot.FeatureUsage> features) {
        return new UsageSnapshot(WINDOW_START, features);
    }

    private static UsageSnapshot.FeatureUsage usage(long resolvedDispatches) {
        Map<DispatchOutcome, Long> outcomes = resolvedDispatches == 0
                ? Map.of()
                : Map.of(DispatchOutcome.RESOLVED, resolvedDispatches);
        return new UsageSnapshot.FeatureUsage(Map.of(), outcomes, WINDOW_START);
    }

    /** Inventory-only metadata stub: only {@code flagKey()} matters to the report. */
    private static FeatureMetadata<Object> compiledFeature(String flagKey) {
        return new FeatureMetadata<>() {
            @Override
            public Class<Object> featureType() {
                return Object.class;
            }

            @Override
            public String flagKey() {
                return flagKey;
            }

            @Override
            public FallbackStrategy fallbackStrategy() {
                return FallbackStrategy.EXCEPTION;
            }

            @Override
            public Map<String, Supplier<Object>> variantSuppliers() {
                return Map.of();
            }

            @Override
            public Supplier<Object> defaultVariantSupplier() {
                return null;
            }

            @Override
            public Object createProxy(FlagProvider flagProvider, Map<String, Supplier<Object>> variants,
                                      Supplier<Object> defaultVariant) {
                throw new UnsupportedOperationException("inventory-only test metadata is never dispatched");
            }
        };
    }
}
