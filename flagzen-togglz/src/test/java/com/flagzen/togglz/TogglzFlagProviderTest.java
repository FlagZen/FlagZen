package com.flagzen.togglz;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.togglz.core.Feature;
import org.togglz.core.manager.FeatureManager;
import org.togglz.core.repository.FeatureState;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Tests {@link TogglzFlagProvider} through the {@link FlagProvider} port.
 *
 * <p>FeatureManager is the infrastructure boundary (driven port), so it is mocked.
 * Each case exercises boolean flag resolution, absence detection, and case-insensitive lookup.
 */
class TogglzFlagProviderTest {

    enum TestFeature implements Feature {
        DARK_MODE, CHECKOUT_FLOW
    }

    static Stream<Arguments> booleanFlagResolutionCases() {
        return Stream.of(
                // Enabled feature returns true
                Arguments.of("DARK_MODE", new FeatureState(TestFeature.DARK_MODE, true), Optional.of(true)),
                // Disabled feature returns false
                Arguments.of("DARK_MODE", new FeatureState(TestFeature.DARK_MODE, false), Optional.of(false)),
                // Unknown feature returns empty
                Arguments.of("NONEXISTENT", null, Optional.empty()),
                // Null state returns empty
                Arguments.of("CHECKOUT_FLOW", null, Optional.empty())
        );
    }

    @ParameterizedTest
    @CsvSource({"checkout-flow", "Checkout-Flow", "CHECKOUT-FLOW", "checkout_flow"})
    void resolvesKebabCaseKeysToUnderscoredFeatureNames(String key) {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.CHECKOUT_FLOW))
                .thenReturn(new FeatureState(TestFeature.CHECKOUT_FLOW, true));
        when(featureManager.isActive(TestFeature.CHECKOUT_FLOW)).thenReturn(true);

        assertThat(TogglzFlagProvider.create(featureManager).getBoolean(key)).contains(true);
    }

    @ParameterizedTest(name = "getBoolean(\"{0}\") with state {1} returns {2}")
    @MethodSource("booleanFlagResolutionCases")
    void resolvesBooleanFlagFromTogglzFeatureState(
            String key,
            FeatureState state,
            Optional<Boolean> expected) {

        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));

        // For known features, configure getFeatureState; state may be null for null-state case
        if (!"NONEXISTENT".equals(key)) {
            Feature feature = TestFeature.valueOf(key);
            when(featureManager.getFeatureState(feature)).thenReturn(state);
            when(featureManager.isActive(feature)).thenReturn(state != null && state.isEnabled());
        }

        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        assertThat(provider.getBoolean(key)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "getBoolean(\"{0}\") resolves case-insensitively")
    @MethodSource("caseInsensitiveLookupCases")
    void resolvesBooleanFlagCaseInsensitively(String key, Optional<Boolean> expected) {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(new FeatureState(TestFeature.DARK_MODE, true));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(true);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        assertThat(provider.getBoolean(key)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "enabled={0}, isActive={1} resolves to {1}")
    @CsvSource({"true,false", "false,true"})
    void booleanFollowsFeatureManagerIsActiveNotRawEnabledFlag(boolean enabled, boolean active) {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(new FeatureState(TestFeature.DARK_MODE, enabled));
        // Activation strategies (username, gradual rollout) and the UserProvider act inside isActive
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(active);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        assertThat(provider.getBoolean("DARK_MODE")).contains(active);
    }

    static Stream<Arguments> caseInsensitiveLookupCases() {
        return Stream.of(
                Arguments.of("dark_mode", Optional.of(true)),
                Arguments.of("Dark_Mode", Optional.of(true)),
                Arguments.of("DARK_MODE", Optional.of(true)),
                Arguments.of("dark_MODE", Optional.of(true))
        );
    }

    // --- getString: strategy parameter resolution ---

    static Stream<Arguments> stringFlagResolutionCases() {
        return Stream.of(
                // Feature with "value" parameter returns the parameter value
                Arguments.of("DARK_MODE", featureWithParameter(TestFeature.DARK_MODE, true, "premium"),
                        Optional.of("premium")),
                // Feature without "value" parameter returns enabled state as string
                Arguments.of("DARK_MODE", new FeatureState(TestFeature.DARK_MODE, true),
                        Optional.of("true")),
                // A disabled feature serves nothing, with or without a "value" parameter
                Arguments.of("DARK_MODE", new FeatureState(TestFeature.DARK_MODE, false),
                        Optional.empty()),
                Arguments.of("DARK_MODE", featureWithParameter(TestFeature.DARK_MODE, false, "premium"),
                        Optional.empty()),
                // Feature with empty "value" parameter falls back to enabled state
                Arguments.of("DARK_MODE", featureWithParameter(TestFeature.DARK_MODE, true, ""),
                        Optional.of("true")),
                // Unknown feature returns empty
                Arguments.of("NONEXISTENT", null, Optional.empty())
        );
    }

    @ParameterizedTest(name = "getString(\"{0}\") with state {1} returns {2}")
    @MethodSource("stringFlagResolutionCases")
    void resolvesStringFlagFromTogglzStrategyParameter(
            String key,
            FeatureState state,
            Optional<String> expected) {

        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));

        if (!"NONEXISTENT".equals(key)) {
            Feature feature = TestFeature.valueOf(key);
            when(featureManager.getFeatureState(feature)).thenReturn(state);
            when(featureManager.isActive(feature)).thenReturn(state != null && state.isEnabled());
        }

        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        assertThat(provider.getString(key)).isEqualTo(expected);
    }

    @ParameterizedTest(name = "enabled={0}, isActive={1}: getString resolves to {2}")
    @CsvSource({"true,false,", "false,true,premium"})
    void stringFollowsFeatureManagerIsActiveNotRawEnabledFlag(boolean enabled, boolean active, String expected) {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(featureWithParameter(TestFeature.DARK_MODE, enabled, "premium"));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(active);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        assertThat(provider.getString("DARK_MODE")).isEqualTo(Optional.ofNullable(expected));
    }

    private static FlagProvider providerWithDisabledFeatureCarryingNumericParameter() {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(featureWithParameter(TestFeature.DARK_MODE, false, "42"));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(false);

        return TogglzFlagProvider.create(featureManager);
    }

    @Test
    void disabledFeatureServesNoIntValue() {
        FlagProvider provider = providerWithDisabledFeatureCarryingNumericParameter();

        assertThat(provider.getInt("DARK_MODE")).isEmpty();
    }

    @Test
    void disabledFeatureServesNoLongValue() {
        FlagProvider provider = providerWithDisabledFeatureCarryingNumericParameter();

        assertThat(provider.getLong("DARK_MODE")).isEmpty();
    }

    @Test
    void disabledFeatureServesNoDoubleValue() {
        FlagProvider provider = providerWithDisabledFeatureCarryingNumericParameter();

        assertThat(provider.getDouble("DARK_MODE")).isEmpty();
    }

    // --- Numeric types parse correctly from getString via FlagProvider defaults ---

    @ParameterizedTest(name = "getInt(\"{0}\") with value parameter \"{1}\" returns {2}")
    @CsvSource({
            "DARK_MODE, 42, 42",
            "DARK_MODE, -7, -7"
    })
    void resolvesIntFlagViaStringParsing(String key, String paramValue, int expected) {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(featureWithParameter(TestFeature.DARK_MODE, true, paramValue));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(true);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        assertThat(provider.getInt(key)).isEqualTo(OptionalInt.of(expected));
    }

    @Test
    void resolvesDoubleFlagViaStringParsing() {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(featureWithParameter(TestFeature.DARK_MODE, true, "3.14"));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(true);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        assertThat(provider.getDouble("DARK_MODE")).isEqualTo(OptionalDouble.of(3.14));
    }

    // --- Context-aware overloads delegate to non-context versions ---

    @Test
    void contextAwareGetStringDelegatesToNonContextVersion() {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(featureWithParameter(TestFeature.DARK_MODE, true, "premium"));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(true);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);
        EvaluationContext context = EvaluationContext.builder()
                .targetingKey("user-123")
                .build();

        assertThat(provider.getString("DARK_MODE", context))
                .isEqualTo(provider.getString("DARK_MODE"));
    }

    @Test
    void contextAwareGetBooleanDelegatesToNonContextVersion() {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(new FeatureState(TestFeature.DARK_MODE, true));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(true);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);
        EvaluationContext context = EvaluationContext.builder()
                .targetingKey("user-123")
                .build();

        assertThat(provider.getBoolean("DARK_MODE", context))
                .isEqualTo(provider.getBoolean("DARK_MODE"));
    }

    // --- One-time INFO log on first context-aware call ---

    @Test
    void logsInfoWarningOnFirstContextAwareCall() {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(new FeatureState(TestFeature.DARK_MODE, true));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(true);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);
        EvaluationContext context = EvaluationContext.builder()
                .targetingKey("user-123")
                .build();

        List<LogRecord> records = captureLogsFor(TogglzFlagProvider.class, () ->
                provider.getString("DARK_MODE", context));

        assertThat(records)
                .hasSize(1)
                .first()
                .satisfies(record -> {
                    assertThat(record.getLevel()).isEqualTo(Level.INFO);
                    assertThat(record.getMessage()).contains("does not support explicit EvaluationContext");
                });
    }

    @Test
    void doesNotLogWarningOnSubsequentContextAwareCalls() {
        FeatureManager featureManager = mock(FeatureManager.class);
        when(featureManager.getFeatures()).thenReturn(Set.of(TestFeature.values()));
        when(featureManager.getFeatureState(TestFeature.DARK_MODE))
                .thenReturn(new FeatureState(TestFeature.DARK_MODE, true));
        when(featureManager.isActive(TestFeature.DARK_MODE)).thenReturn(true);

        FlagProvider provider = TogglzFlagProvider.create(featureManager);
        EvaluationContext context = EvaluationContext.builder()
                .targetingKey("user-123")
                .build();

        // First call - triggers the warning
        provider.getString("DARK_MODE", context);

        // Second call - should NOT log again
        List<LogRecord> records = captureLogsFor(TogglzFlagProvider.class, () ->
                provider.getBoolean("DARK_MODE", context));

        assertThat(records).isEmpty();
    }

    private static List<LogRecord> captureLogsFor(Class<?> clazz, Runnable action) {
        Logger logger = Logger.getLogger(clazz.getName());
        List<LogRecord> records = new ArrayList<>();
        Handler handler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                records.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        logger.addHandler(handler);
        try {
            action.run();
        } finally {
            logger.removeHandler(handler);
        }
        return records;
    }

    private static FeatureState featureWithParameter(Feature feature, boolean enabled, String value) {
        FeatureState state = new FeatureState(feature, enabled);
        state.setParameter("value", value);
        return state;
    }
}
