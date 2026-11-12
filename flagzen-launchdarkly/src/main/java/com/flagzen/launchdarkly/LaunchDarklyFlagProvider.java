package com.flagzen.launchdarkly;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.FlagProvider;
import com.launchdarkly.sdk.ContextKind;
import com.launchdarkly.sdk.EvaluationDetail;
import com.launchdarkly.sdk.EvaluationReason;
import com.launchdarkly.sdk.LDContext;
import com.launchdarkly.sdk.LDValue;
import com.launchdarkly.sdk.server.interfaces.LDClientInterface;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * A {@link FlagProvider} that delegates flag resolution to the LaunchDarkly Java Server SDK.
 *
 * <p>This adapter bridges FlagZen's typed flag resolution with LaunchDarkly's feature flag
 * service. Flag values are resolved using native typed variation methods to avoid string
 * round-tripping.
 *
 * <p>Absence detection is reason-kind-based (ADR-021):
 * <ul>
 *   <li>{@code ERROR} — flag not found, malformed, or wrong type → empty</li>
 *   <li>{@code PREREQUISITE_FAILED} — LaunchDarkly serves the flag's off variation, a value it
 *       deliberately serves → resolved value; with no variation index → empty</li>
 *   <li>{@code OFF} — flag is off, returns the configured off-variation value (not empty);
 *       when no off-variation is configured LaunchDarkly returns the caller default with no
 *       variation index, which is treated as absent → empty</li>
 *   <li>{@code FALLTHROUGH}, {@code TARGET_MATCH}, {@code RULE_MATCH} — resolved value</li>
 * </ul>
 *
 * <p>A flag that serves JSON {@code null} has no string value: {@code getString} returns empty.
 *
 * <p>Usage:
 * <pre>{@code
 * LDClient ldClient = new LDClient("sdk-key");
 * FlagProvider provider = LaunchDarklyFlagProvider.create(ldClient);
 * Optional<String> value = provider.getString("my-flag");
 * }</pre>
 */
public final class LaunchDarklyFlagProvider implements FlagProvider {

    private static final LDContext ANONYMOUS_CONTEXT = LDContext.builder(ContextKind.DEFAULT, "anonymous")
            .anonymous(true)
            .build();

    private final LDClientInterface client;

    private LaunchDarklyFlagProvider(LDClientInterface client) {
        this.client = client;
    }

    /**
     * Creates a provider using the given LaunchDarkly client.
     *
     * @param client the LaunchDarkly client to delegate to
     * @return a new {@link LaunchDarklyFlagProvider}
     */
    public static LaunchDarklyFlagProvider create(LDClientInterface client) {
        return new LaunchDarklyFlagProvider(client);
    }

    @Override
    public Optional<String> getString(String key) {
        EvaluationDetail<String> detail = client.stringVariationDetail(key, ANONYMOUS_CONTEXT, "");
        return isAbsent(detail) ? Optional.empty() : stringValue(detail);
    }

    @Override
    public Optional<Boolean> getBoolean(String key) {
        EvaluationDetail<Boolean> detail = client.boolVariationDetail(key, ANONYMOUS_CONTEXT, false);
        return isAbsent(detail) ? Optional.empty() : Optional.of(detail.getValue());
    }

    @Override
    public OptionalInt getInt(String key) {
        EvaluationDetail<LDValue> detail = client.jsonValueVariationDetail(key, ANONYMOUS_CONTEXT, LDValue.ofNull());
        return toInt(detail);
    }

    @Override
    public OptionalDouble getDouble(String key) {
        EvaluationDetail<Double> detail = client.doubleVariationDetail(key, ANONYMOUS_CONTEXT, 0.0);
        return isAbsent(detail) ? OptionalDouble.empty() : OptionalDouble.of(detail.getValue());
    }

    @Override
    public OptionalLong getLong(String key) {
        EvaluationDetail<LDValue> detail = client.jsonValueVariationDetail(key, ANONYMOUS_CONTEXT, LDValue.ofNull());
        return toLong(detail);
    }

    @Override
    public Optional<String> getString(String key, EvaluationContext context) {
        LDContext ldContext = EvaluationContextMapper.toLDContext(context);
        EvaluationDetail<String> detail = client.stringVariationDetail(key, ldContext, "");
        return isAbsent(detail) ? Optional.empty() : stringValue(detail);
    }

    @Override
    public Optional<Boolean> getBoolean(String key, EvaluationContext context) {
        LDContext ldContext = EvaluationContextMapper.toLDContext(context);
        EvaluationDetail<Boolean> detail = client.boolVariationDetail(key, ldContext, false);
        return isAbsent(detail) ? Optional.empty() : Optional.of(detail.getValue());
    }

    @Override
    public OptionalInt getInt(String key, EvaluationContext context) {
        LDContext ldContext = EvaluationContextMapper.toLDContext(context);
        EvaluationDetail<LDValue> detail = client.jsonValueVariationDetail(key, ldContext, LDValue.ofNull());
        return toInt(detail);
    }

    @Override
    public OptionalDouble getDouble(String key, EvaluationContext context) {
        LDContext ldContext = EvaluationContextMapper.toLDContext(context);
        EvaluationDetail<Double> detail = client.doubleVariationDetail(key, ldContext, 0.0);
        return isAbsent(detail) ? OptionalDouble.empty() : OptionalDouble.of(detail.getValue());
    }

    @Override
    public OptionalLong getLong(String key, EvaluationContext context) {
        LDContext ldContext = EvaluationContextMapper.toLDContext(context);
        EvaluationDetail<LDValue> detail = client.jsonValueVariationDetail(key, ldContext, LDValue.ofNull());
        return toLong(detail);
    }

    /**
     * Mirrors the {@link FlagProvider} defaults ({@code Integer.parseInt}): a value that is not a
     * whole number in int range is absent, never truncated.
     */
    private OptionalInt toInt(EvaluationDetail<LDValue> detail) {
        OptionalLong whole = toLong(detail);
        if (whole.isEmpty() || whole.getAsLong() < Integer.MIN_VALUE || whole.getAsLong() > Integer.MAX_VALUE) {
            return OptionalInt.empty();
        }
        return OptionalInt.of((int) whole.getAsLong());
    }

    /**
     * Mirrors {@code Long.parseLong}: a non-numeric, non-integral or out-of-range value is absent,
     * never truncated or clamped.
     */
    private OptionalLong toLong(EvaluationDetail<LDValue> detail) {
        if (isAbsent(detail) || !detail.getValue().isNumber()) {
            return OptionalLong.empty();
        }
        double number = detail.getValue().doubleValue();
        // 2^63 is the first double above Long.MAX_VALUE; longValue() would clamp it.
        if (number != Math.rint(number) || number >= 0x1p63 || number < -0x1p63) {
            return OptionalLong.empty();
        }
        return OptionalLong.of(detail.getValue().longValue());
    }

    /** A flag serving JSON null has a variation but no string: absent, never an empty string. */
    private Optional<String> stringValue(EvaluationDetail<String> detail) {
        return Optional.ofNullable(detail.getValue());
    }

    private boolean isAbsent(EvaluationDetail<?> detail) {
        EvaluationReason.Kind kind = detail.getReason().getKind();
        return detail.isDefaultValue() || kind == EvaluationReason.Kind.ERROR;
    }
}
