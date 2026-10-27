package com.flagzen.spi;

import com.flagzen.FeatureType;

import java.util.Optional;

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
 * be able to BUILD a correct key rather than only to be refused for a wrong one.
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

    /**
     * Returns the canonical form of the value the given key denotes for the given declared
     * type, or {@link Optional#empty()} when the declared type holds no value the key
     * denotes at all.
     *
     * <p>Empty is "this key names no value of this type" -- the case that would otherwise
     * reach the generated proxy factory as a {@link NumberFormatException}, or, for
     * {@code BOOLEAN}, bind the variant to {@code false} in silence.
     *
     * @param declaredType the feature's declared value type
     * @param key the variant key as it arrives
     * @return the canonical form of the denoted value, or empty when there is none
     */
    public static Optional<String> canonicalFormOf(FeatureType declaredType, String key) {
        if (key == null) {
            return Optional.empty();
        }
        return switch (declaredType) {
            case INT -> parsed(key, text -> ofInt(Integer.parseInt(text)));
            case LONG -> parsed(key, text -> ofLong(Long.parseLong(text)));
            case DOUBLE -> parsed(key, text -> ofDouble(Double.parseDouble(text)));
            case BOOLEAN -> canonicalBoolean(key);
            case STRING -> Optional.of(ofString(key));
        };
    }

    /**
     * Returns true when the given key is the canonical form of a value of the declared
     * type -- the only shape a merged variant map may carry.
     *
     * @param declaredType the feature's declared value type
     * @param key the variant key as it arrives
     * @return true when the key may be admitted
     */
    public static boolean isCanonical(FeatureType declaredType, String key) {
        return canonicalFormOf(declaredType, key)
                .filter(canonical -> canonical.equals(key))
                .isPresent();
    }

    private static Optional<String> canonicalBoolean(String key) {
        if (ofBoolean(true).equals(key) || ofBoolean(false).equals(key)) {
            return Optional.of(key);
        }
        return Optional.empty();
    }

    /**
     * Applies one numeric parse, turning its refusal into {@link Optional#empty()}:
     * {@code NumberFormatException} is how the JDK reports "no value of this type", and
     * this class answers that question rather than propagating the failure.
     */
    private static Optional<String> parsed(String key, Parse parse) {
        try {
            return Optional.of(parse.apply(key));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    /** One numeric parse-and-render step. */
    private interface Parse {
        String apply(String key);
    }
}
