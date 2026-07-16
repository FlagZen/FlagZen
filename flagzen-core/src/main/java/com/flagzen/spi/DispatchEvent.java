package com.flagzen.spi;

/**
 * Immutable event describing one flag dispatch, delivered to every registered
 * {@link DispatchHook}.
 *
 * <p>All values are the verbatim {@code @Feature}/{@code @Variant} annotation values --
 * no renaming, no normalization.
 *
 * @param featureKey the {@code @Feature} flag key, verbatim
 * @param outcome the kind of outcome this dispatch produced
 * @param variantValue the matched {@code @Variant} value; {@code null} unless the
 *        outcome is {@link DispatchOutcome#RESOLVED}
 * @param rawFlagValue the provider-returned raw flag value as a string, or {@code null}
 *        if no value was found. <strong>Unbounded cardinality:</strong> consumers must
 *        never key aggregations on this value.
 */
public record DispatchEvent(String featureKey, DispatchOutcome outcome, String variantValue, String rawFlagValue) {
}
