package com.flagzen.spi;

/**
 * Immutable event describing one flag dispatch, delivered to every registered
 * {@link DispatchHook}.
 *
 * <p>{@code featureKey} is the verbatim {@code @Feature} value. {@code variantValue}
 * names the variant that matched, never the raw flag value: the variant's declared value
 * in its canonical {@link VariantKey} form, or, for a condition-only variant that declares
 * no value, the variant class's fully qualified name. A {@code @Condition} or
 * {@code @CloseTo} match therefore reports the same {@code variantValue} for every raw
 * value it accepts, which keeps the value's cardinality bounded by the declared variants
 * (ADR-026, amended 2026-10-30).
 *
 * @param featureKey the {@code @Feature} flag key, verbatim
 * @param outcome the kind of outcome this dispatch produced
 * @param variantValue the matched variant's canonical declared value, or its fully
 *        qualified class name when it declares none; {@code null} unless the outcome is
 *        {@link DispatchOutcome#RESOLVED}. Bounded cardinality: safe to aggregate on
 * @param rawFlagValue the provider-returned raw flag value as a string, or {@code null}
 *        if no value was found. <strong>Unbounded cardinality:</strong> consumers must
 *        never key aggregations on this value.
 */
public record DispatchEvent(String featureKey, DispatchOutcome outcome, String variantValue, String rawFlagValue) {
}
