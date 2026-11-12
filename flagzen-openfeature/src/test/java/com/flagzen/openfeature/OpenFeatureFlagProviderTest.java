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

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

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

    // -- missing flag: absent --

    @Test
    void missingFlagIsAbsentForEveryType() {
        FlagProvider provider = inMemory();

        assertThat(provider.getString("missing")).isEmpty();
        assertThat(provider.getBoolean("missing")).isEmpty();
        assertThat(provider.getInt("missing")).isEmpty();
        assertThat(provider.getLong("missing")).isEmpty();
        assertThat(provider.getDouble("missing")).isEmpty();
    }

    @Test
    void missingFlagIsAbsentWithContext() {
        FlagProvider provider = inMemory();
        EvaluationContext context = EvaluationContext.builder().targetingKey("u1").build();

        assertThat(provider.getString("missing", context)).isEmpty();
        assertThat(provider.getBoolean("missing", context)).isEmpty();
        assertThat(provider.getInt("missing", context)).isEmpty();
        assertThat(provider.getLong("missing", context)).isEmpty();
        assertThat(provider.getDouble("missing", context)).isEmpty();
    }

    // -- served flags: present --

    @Test
    void configuredFlagsResolveToTheirValues() {
        FlagProvider provider = inMemory();

        assertThat(provider.getString("text")).contains("hello");
        assertThat(provider.getBoolean("enabled")).contains(true);
        assertThat(provider.getInt("count")).hasValue(3);
        assertThat(provider.getLong("count")).hasValue(3L);
        assertThat(provider.getDouble("ratio")).hasValue(0.25);
    }

    @Test
    void configuredFlagsResolveWithContext() {
        FlagProvider provider = inMemory();
        EvaluationContext context = EvaluationContext.builder().targetingKey("u1").attribute("plan", "pro").build();

        assertThat(provider.getString("text", context)).contains("hello");
        assertThat(provider.getBoolean("enabled", context)).contains(true);
        assertThat(provider.getInt("count", context)).hasValue(3);
        assertThat(provider.getLong("count", context)).hasValue(3L);
        assertThat(provider.getDouble("ratio", context)).hasValue(0.25);
    }

    // -- DEFAULT reason: present (the provider decides) --

    @Test
    void defaultReasonIsPresentForEveryType() {
        FlagProvider provider = providerServing(Reason.DEFAULT, null);

        assertThat(provider.getString("f")).contains("served");
        assertThat(provider.getBoolean("f")).contains(true);
        assertThat(provider.getInt("f")).hasValue(7);
        assertThat(provider.getLong("f")).hasValue(7L);
        assertThat(provider.getDouble("f")).hasValue(7.5);
    }

    @Test
    void defaultReasonIsPresentWithContext() {
        FlagProvider provider = providerServing(Reason.DEFAULT, null);
        EvaluationContext context = EvaluationContext.builder().targetingKey("u1").build();

        assertThat(provider.getString("f", context)).contains("served");
        assertThat(provider.getBoolean("f", context)).contains(true);
        assertThat(provider.getInt("f", context)).hasValue(7);
        assertThat(provider.getLong("f", context)).hasValue(7L);
        assertThat(provider.getDouble("f", context)).hasValue(7.5);
    }

    // -- error codes: absent --

    @Test
    void errorCodeIsAbsentEvenWhenTheProviderReportsAValue() {
        FlagProvider provider = providerServing(Reason.ERROR, ErrorCode.GENERAL);

        assertThat(provider.getString("f")).isEmpty();
        assertThat(provider.getBoolean("f")).isEmpty();
        assertThat(provider.getInt("f")).isEmpty();
        assertThat(provider.getLong("f")).isEmpty();
        assertThat(provider.getDouble("f")).isEmpty();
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
