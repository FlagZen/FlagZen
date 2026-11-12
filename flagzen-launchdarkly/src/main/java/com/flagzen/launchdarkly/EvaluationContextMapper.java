package com.flagzen.launchdarkly;

import com.flagzen.EvaluationContext;
import com.launchdarkly.sdk.ContextBuilder;
import com.launchdarkly.sdk.ContextKind;
import com.launchdarkly.sdk.LDContext;
import com.launchdarkly.sdk.LDValue;

import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

/**
 * Maps a FlagZen {@link EvaluationContext} to a LaunchDarkly {@link LDContext}.
 *
 * <p>Supported attribute types: {@link String}, {@link Boolean}, {@link Integer},
 * {@link Long}, {@link Double}. Null values are skipped silently.
 * Unsupported types are skipped with a warning log.
 *
 * <p>The attribute names {@code key}, {@code kind}, {@code anonymous} and {@code _meta} are
 * reserved: the LaunchDarkly SDK treats them as built-in context fields, so setting them as
 * attributes would silently replace the targeting key, the context kind or the anonymous flag,
 * or, for {@code _meta}, be dropped. The mapper rejects them with an
 * {@link IllegalArgumentException}. {@code name} is not reserved; FlagZen
 * does not set it, so it stays an ordinary attribute.
 */
final class EvaluationContextMapper {

    private static final Logger LOGGER = Logger.getLogger(EvaluationContextMapper.class.getName());

    private static final Set<String> RESERVED_ATTRIBUTES = Set.of("key", "kind", "anonymous", "_meta");

    private EvaluationContextMapper() {
    }

    /**
     * Converts a FlagZen evaluation context to a LaunchDarkly context.
     *
     * <p>If the targeting key is {@code null}, the resulting context is anonymous
     * with key "anonymous".
     *
     * @param context the FlagZen evaluation context, must not be null
     * @return an {@link LDContext} with mapped targeting key and attributes
     * @throws IllegalArgumentException if an attribute is named {@code key}, {@code kind},
     *                                  {@code anonymous} or {@code _meta}
     */
    static LDContext toLDContext(EvaluationContext context) {
        String targetingKey = context.targetingKey();
        var builder = (targetingKey != null)
                ? LDContext.builder(ContextKind.DEFAULT, targetingKey)
                : LDContext.builder(ContextKind.DEFAULT, "anonymous").anonymous(true);

        for (Map.Entry<String, Object> entry : context.attributes().entrySet()) {
            addAttribute(builder, entry.getKey(), entry.getValue());
        }

        return builder.build();
    }

    private static void addAttribute(ContextBuilder builder, String key, Object value) {
        if (RESERVED_ATTRIBUTES.contains(key)) {
            throw new IllegalArgumentException("Attribute name '" + key
                    + "' is reserved by LaunchDarkly (it is a built-in context field);"
                    + " choose another name. Reserved names: key, kind, anonymous, _meta.");
        }
        if (value == null) {
            return;
        }
        if (value instanceof String stringValue) {
            builder.set(key, LDValue.of(stringValue));
        } else if (value instanceof Boolean booleanValue) {
            builder.set(key, LDValue.of(booleanValue));
        } else if (value instanceof Integer intValue) {
            builder.set(key, LDValue.of(intValue));
        } else if (value instanceof Long longValue) {
            builder.set(key, LDValue.of(longValue));
        } else if (value instanceof Double doubleValue) {
            builder.set(key, LDValue.of(doubleValue));
        } else {
            LOGGER.warning("Unsupported attribute type for key '" + key
                    + "': " + value.getClass().getName() + ". Attribute skipped.");
        }
    }
}
