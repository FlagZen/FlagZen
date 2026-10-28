package com.flagzen.spi;

/**
 * Sole owner of the canonical string form of a typed variant value.
 *
 * <p>A variant map is keyed by strings at every boundary -- generated metadata, a
 * {@link VariantContribution} and the merge between them -- and the feature's own
 * generated proxy factory parses those keys into its declared type. The spelling of a
 * key is therefore not a presentation detail: it decides whether the parse succeeds,
 * and whether two keys that look different denote the same typed value.
 *
 * <p>A key is CANONICAL for a declared type when the string form of its parsed value
 * equals the key itself. That one rule makes the parse injective, which is what carries
 * the merge's order-independence through the conversion: {@code "1"}, {@code "01"} and
 * {@code "+1"} all parse to the same int, so admitting more than one spelling would let
 * classpath order decide which class serves the value 1.
 *
 * <p>Public, not internal, because a hand-written {@link VariantContribution} needs to
 * be able to BUILD a correct key rather than only to be refused for a wrong one. The
 * check that refuses a wrong one at startup is internal and not part of this API.
 *
 * <p>{@code BOOLEAN} is deliberately not parsed with {@link Boolean#parseBoolean}, which
 * is total and answers {@code false} for every string that is not {@code "true"}. Only
 * {@code "true"} and {@code "false"} are values of the type; anything else has no parsed
 * value at all, and reporting one would name a value nobody wrote.
 */
public final class VariantKey {

    private VariantKey() {
    }

    /**
     * Returns the canonical key for an {@code INT} variant value.
     *
     * @param value the declared int value
     * @return its canonical key
     */
    public static String ofInt(int value) {
        return String.valueOf(value);
    }

    /**
     * Returns the canonical key for a {@code LONG} variant value.
     *
     * @param value the declared long value
     * @return its canonical key
     */
    public static String ofLong(long value) {
        return String.valueOf(value);
    }

    /**
     * Returns the canonical key for a {@code DOUBLE} variant value.
     *
     * @param value the declared double value
     * @return its canonical key
     */
    public static String ofDouble(double value) {
        return String.valueOf(value);
    }

    /**
     * Returns the canonical key for a {@code BOOLEAN} variant value.
     *
     * @param value the declared boolean value
     * @return {@code "true"} or {@code "false"}
     */
    public static String ofBoolean(boolean value) {
        return String.valueOf(value);
    }

    /**
     * Returns the canonical key for a {@code STRING} variant value, which is the value
     * itself: every string is its own canonical form.
     *
     * @param value the declared string value
     * @return the same value
     */
    public static String ofString(String value) {
        return value;
    }
}
