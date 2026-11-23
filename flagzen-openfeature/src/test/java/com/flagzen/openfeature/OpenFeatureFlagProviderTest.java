package com.flagzen.openfeature;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.FlagProvider;
import dev.openfeature.sdk.Client;
import dev.openfeature.sdk.ErrorCode;
import dev.openfeature.sdk.FeatureProvider;
import dev.openfeature.sdk.Metadata;
import dev.openfeature.sdk.OpenFeatureAPI;
import dev.openfeature.sdk.ProviderEvaluation;
import dev.openfeature.sdk.Reason;
import dev.openfeature.sdk.Value;
import dev.openfeature.sdk.providers.memory.Flag;
import dev.openfeature.sdk.providers.memory.InMemoryProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Map;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Tests {@link OpenFeatureFlagProvider} against real OpenFeature clients.
 *
 * <p>Ruling 2026-10-30 ("the provider decides"): a value the OpenFeature provider deliberately
 * serves is present, including a {@code DEFAULT} reason (flagd serves the flag's configured
 * default variant that way). Only an error code, including {@code FLAG_NOT_FOUND}, is absent.
 */
class OpenFeatureFlagProviderTest {

    private static final AtomicInteger DOMAINS = new AtomicInteger();

    /** Provider whose every evaluation reports the configured reason, value and error code. */
    private static final class FixedProvider implements FeatureProvider {
        private final Reason reason;
        private final ErrorCode errorCode;

        FixedProvider(Reason reason, ErrorCode errorCode) {
            this.reason = reason;
            this.errorCode = errorCode;
        }

        @Override
        public Metadata getMetadata() {
            return () -> "fixed";
        }

        private <T> ProviderEvaluation<T> serve(T value) {
            var builder = ProviderEvaluation.<T>builder().value(value).reason(reason.toString());
            if (errorCode != null) {
                builder.errorCode(errorCode);
            }
            return builder.build();
        }

        @Override
        public ProviderEvaluation<Boolean> getBooleanEvaluation(String key, Boolean d, dev.openfeature.sdk.EvaluationContext c) {
            return serve(true);
        }

        @Override
        public ProviderEvaluation<String> getStringEvaluation(String key, String d, dev.openfeature.sdk.EvaluationContext c) {
            return serve("served");
        }

        @Override
        public ProviderEvaluation<Integer> getIntegerEvaluation(String key, Integer d, dev.openfeature.sdk.EvaluationContext c) {
            return serve(7);
        }

        @Override
        public ProviderEvaluation<Double> getDoubleEvaluation(String key, Double d, dev.openfeature.sdk.EvaluationContext c) {
            return serve(7.5);
        }

        @Override
        public ProviderEvaluation<Value> getObjectEvaluation(String key, Value d, dev.openfeature.sdk.EvaluationContext c) {
            return serve(d);
        }
    }

    private static FlagProvider providerServing(Reason reason, ErrorCode errorCode) {
        return OpenFeatureFlagProvider.create(clientFor(new FixedProvider(reason, errorCode)));
    }

    private static Client clientFor(FeatureProvider featureProvider) {
        String domain = "provider-test-" + DOMAINS.incrementAndGet();
        OpenFeatureAPI api = OpenFeatureAPI.getInstance();
        api.setProviderAndWait(domain, featureProvider);
        return api.getClient(domain);
    }

    private static FlagProvider inMemory() {
        Map<String, Flag<?>> flags = Map.of(
                "text", Flag.builder().variant("on", "hello").defaultVariant("on").build(),
                "enabled", Flag.builder().variant("on", true).defaultVariant("on").build(),
                "count", Flag.builder().variant("on", 3).defaultVariant("on").build(),
                "ratio", Flag.builder().variant("on", 0.25).defaultVariant("on").build());
        return OpenFeatureFlagProvider.create(clientFor(new InMemoryProvider(flags)));
    }

    /** One typed accessor of {@link FlagProvider}, so each test performs one read per invocation. */
    private enum ValueType {
        STRING {
            @Override Object read(FlagProvider provider, String key) { return provider.getString(key); }
            @Override Object read(FlagProvider provider, String key, EvaluationContext context) { return provider.getString(key, context); }
            @Override Object absent() { return Optional.empty(); }
        },
        BOOLEAN {
            @Override Object read(FlagProvider provider, String key) { return provider.getBoolean(key); }
            @Override Object read(FlagProvider provider, String key, EvaluationContext context) { return provider.getBoolean(key, context); }
            @Override Object absent() { return Optional.empty(); }
        },
        INT {
            @Override Object read(FlagProvider provider, String key) { return provider.getInt(key); }
            @Override Object read(FlagProvider provider, String key, EvaluationContext context) { return provider.getInt(key, context); }
            @Override Object absent() { return OptionalInt.empty(); }
        },
        LONG {
            @Override Object read(FlagProvider provider, String key) { return provider.getLong(key); }
            @Override Object read(FlagProvider provider, String key, EvaluationContext context) { return provider.getLong(key, context); }
            @Override Object absent() { return OptionalLong.empty(); }
        },
        DOUBLE {
            @Override Object read(FlagProvider provider, String key) { return provider.getDouble(key); }
            @Override Object read(FlagProvider provider, String key, EvaluationContext context) { return provider.getDouble(key, context); }
            @Override Object absent() { return OptionalDouble.empty(); }
        };

        abstract Object read(FlagProvider provider, String key);

        abstract Object read(FlagProvider provider, String key, EvaluationContext context);

        abstract Object absent();
    }

    static Stream<Arguments> configuredFlags() {
        return Stream.of(
                Arguments.of(ValueType.STRING, "text", Optional.of("hello")),
                Arguments.of(ValueType.BOOLEAN, "enabled", Optional.of(true)),
                Arguments.of(ValueType.INT, "count", OptionalInt.of(3)),
                Arguments.of(ValueType.LONG, "count", OptionalLong.of(3L)),
                Arguments.of(ValueType.DOUBLE, "ratio", OptionalDouble.of(0.25)));
    }

    static Stream<Arguments> servedFlags() {
        return Stream.of(
                Arguments.of(ValueType.STRING, Optional.of("served")),
                Arguments.of(ValueType.BOOLEAN, Optional.of(true)),
                Arguments.of(ValueType.INT, OptionalInt.of(7)),
                Arguments.of(ValueType.LONG, OptionalLong.of(7L)),
                Arguments.of(ValueType.DOUBLE, OptionalDouble.of(7.5)));
    }

    // -- missing flag: absent --

    @ParameterizedTest
    @EnumSource(ValueType.class)
    void missingFlagIsAbsentForEveryType(ValueType type) {
        FlagProvider provider = inMemory();

        Object result = type.read(provider, "missing");

        assertThat(result).isEqualTo(type.absent());
    }

    @ParameterizedTest
    @EnumSource(ValueType.class)
    void missingFlagIsAbsentWithContext(ValueType type) {
        FlagProvider provider = inMemory();
        EvaluationContext context = EvaluationContext.builder().targetingKey("u1").build();

        Object result = type.read(provider, "missing", context);

        assertThat(result).isEqualTo(type.absent());
    }

    // -- served flags: present --

    @ParameterizedTest
    @MethodSource("configuredFlags")
    void configuredFlagsResolveToTheirValues(ValueType type, String key, Object expected) {
        FlagProvider provider = inMemory();

        Object result = type.read(provider, key);

        assertThat(result).isEqualTo(expected);
    }

    @ParameterizedTest
    @MethodSource("configuredFlags")
    void configuredFlagsResolveWithContext(ValueType type, String key, Object expected) {
        FlagProvider provider = inMemory();
        EvaluationContext context = EvaluationContext.builder().targetingKey("u1").attribute("plan", "pro").build();

        Object result = type.read(provider, key, context);

        assertThat(result).isEqualTo(expected);
    }

    // -- DEFAULT reason: present (the provider decides) --

    @ParameterizedTest
    @MethodSource("servedFlags")
    void defaultReasonIsPresentForEveryType(ValueType type, Object expected) {
        FlagProvider provider = providerServing(Reason.DEFAULT, null);

        Object result = type.read(provider, "f");

        assertThat(result).isEqualTo(expected);
    }

    @ParameterizedTest
    @MethodSource("servedFlags")
    void defaultReasonIsPresentWithContext(ValueType type, Object expected) {
        FlagProvider provider = providerServing(Reason.DEFAULT, null);
        EvaluationContext context = EvaluationContext.builder().targetingKey("u1").build();

        Object result = type.read(provider, "f", context);

        assertThat(result).isEqualTo(expected);
    }

    // -- error codes: absent --

    @ParameterizedTest
    @EnumSource(ValueType.class)
    void errorCodeIsAbsentEvenWhenTheProviderReportsAValue(ValueType type) {
        FlagProvider provider = providerServing(Reason.ERROR, ErrorCode.GENERAL);

        Object result = type.read(provider, "f");

        assertThat(result).isEqualTo(type.absent());
    }

    @Test
    void typeMismatchIsAbsent() {
        Map<String, Flag<?>> flags = Map.of("text", Flag.builder().variant("on", "hello").defaultVariant("on").build());
        FlagProvider provider = OpenFeatureFlagProvider.create(clientFor(new InMemoryProvider(flags)));

        assertThat(provider.getBoolean("text")).isEmpty();
    }

    @Test
    void createWithoutClientReportsAbsentWhileNoOpenFeatureProviderIsReady() {
        // Verifies only that create() works without a client and, with the SDK's default no-op
        // provider (NOT_READY), reports absent. It does not prove which client create() binds.
        assertThat(OpenFeatureFlagProvider.create().getString("anything-unconfigured"))
                .as("the default no-op provider is NOT_READY, so every flag is absent")
                .isEmpty();
    }
}
