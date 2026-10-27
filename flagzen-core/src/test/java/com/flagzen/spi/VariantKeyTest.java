package com.flagzen.spi;

import com.flagzen.FeatureType;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the canonical variant key: the one string form each declared value type
 * maps a variant value to, so a contribution's key and a provider's parsed value meet.
 */
class VariantKeyTest {

    @Test
    void eachTypeRendersItsCanonicalForm() {
        assertThat(VariantKey.ofInt(7)).isEqualTo("7");
        assertThat(VariantKey.ofLong(50_000L)).isEqualTo("50000");
        assertThat(VariantKey.ofDouble(0.15)).isEqualTo("0.15");
        assertThat(VariantKey.ofBoolean(true)).isEqualTo("true");
        assertThat(VariantKey.ofString("STREAMLINED")).isEqualTo("STREAMLINED");
    }

    @Test
    void aParseableButNonCanonicalKeyMapsToItsCanonicalForm() {
        assertThat(VariantKey.canonicalFormOf(FeatureType.INT, "01")).contains("1");
        assertThat(VariantKey.canonicalFormOf(FeatureType.LONG, "007")).contains("7");
        assertThat(VariantKey.canonicalFormOf(FeatureType.DOUBLE, "1e2")).contains("100.0");
        assertThat(VariantKey.canonicalFormOf(FeatureType.STRING, "any text")).contains("any text");
    }

    @Test
    void aKeyTheTypeCannotHoldHasNoCanonicalForm() {
        assertThat(VariantKey.canonicalFormOf(FeatureType.INT, "PREMIUM")).isEmpty();
        assertThat(VariantKey.canonicalFormOf(FeatureType.LONG, "9L")).isEmpty();
        assertThat(VariantKey.canonicalFormOf(FeatureType.DOUBLE, "half")).isEmpty();
        assertThat(VariantKey.canonicalFormOf(FeatureType.BOOLEAN, "yes")).isEmpty();
        assertThat(VariantKey.canonicalFormOf(FeatureType.BOOLEAN, "TRUE")).isEmpty();
        assertThat(VariantKey.canonicalFormOf(FeatureType.INT, null)).isEmpty();
    }

    @Test
    void onlyTheCanonicalFormItselfIsCanonical() {
        assertThat(VariantKey.isCanonical(FeatureType.INT, "1")).isTrue();
        assertThat(VariantKey.isCanonical(FeatureType.INT, "01")).isFalse();
        assertThat(VariantKey.isCanonical(FeatureType.INT, "PREMIUM")).isFalse();
        assertThat(VariantKey.isCanonical(FeatureType.BOOLEAN, "false")).isTrue();
        assertThat(VariantKey.isCanonical(FeatureType.DOUBLE, "0.50")).isFalse();
        assertThat(VariantKey.isCanonical(FeatureType.STRING, "0.50")).isTrue();
    }
}
