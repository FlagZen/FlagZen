package com.flagzen.internal;

import com.flagzen.FeatureType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for startup's canonical-key check of contributed variant keys. */
class CanonicalVariantKeyTest {

    @Test
    void aParseableButNonCanonicalKeyMapsToItsCanonicalForm() {
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.INT, "01")).contains("1");
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.LONG, "007")).contains("7");
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.DOUBLE, "1e2")).contains("100.0");
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.STRING, "any text")).contains("any text");
    }

    @Test
    void aKeyTheTypeCannotHoldHasNoCanonicalForm() {
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.INT, "PREMIUM")).isEmpty();
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.LONG, "9L")).isEmpty();
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.DOUBLE, "half")).isEmpty();
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.BOOLEAN, "yes")).isEmpty();
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.BOOLEAN, "TRUE")).isEmpty();
        assertThat(CanonicalVariantKey.canonicalFormOf(FeatureType.INT, null)).isEmpty();
    }

    @Test
    void onlyTheCanonicalFormItselfIsCanonical() {
        assertThat(CanonicalVariantKey.isCanonical(FeatureType.INT, "1")).isTrue();
        assertThat(CanonicalVariantKey.isCanonical(FeatureType.INT, "01")).isFalse();
        assertThat(CanonicalVariantKey.isCanonical(FeatureType.INT, "PREMIUM")).isFalse();
        assertThat(CanonicalVariantKey.isCanonical(FeatureType.BOOLEAN, "false")).isTrue();
        assertThat(CanonicalVariantKey.isCanonical(FeatureType.DOUBLE, "0.50")).isFalse();
        assertThat(CanonicalVariantKey.isCanonical(FeatureType.STRING, "0.50")).isTrue();
    }
}
