package com.flagzen.internal;

import com.flagzen.FeatureType;
import com.flagzen.spi.VariantKey;

import java.util.Optional;

/**
 * Startup's check of a contributed key against the canonical form {@link VariantKey}
 * renders. Internal: a contribution author needs only to build a correct key, so only the
 * builders are public API.
 */
final class CanonicalVariantKey {

    private CanonicalVariantKey() {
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
    static Optional<String> canonicalFormOf(FeatureType declaredType, String key) {
        if (key == null) {
            return Optional.empty();
        }
        return switch (declaredType) {
            case INT -> parsed(key, text -> VariantKey.ofInt(Integer.parseInt(text)));
            case LONG -> parsed(key, text -> VariantKey.ofLong(Long.parseLong(text)));
            case DOUBLE -> parsed(key, text -> VariantKey.ofDouble(Double.parseDouble(text)));
            case BOOLEAN -> canonicalBoolean(key);
            case STRING -> Optional.of(VariantKey.ofString(key));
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
    static boolean isCanonical(FeatureType declaredType, String key) {
        return canonicalFormOf(declaredType, key)
                .filter(canonical -> canonical.equals(key))
                .isPresent();
    }

    private static Optional<String> canonicalBoolean(String key) {
        if (VariantKey.ofBoolean(true).equals(key) || VariantKey.ofBoolean(false).equals(key)) {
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
