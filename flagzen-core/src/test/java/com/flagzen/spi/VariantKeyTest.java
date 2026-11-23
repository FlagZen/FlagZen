package com.flagzen.spi;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the canonical variant key: the one string form each declared value type
 * maps a variant value to, so a contribution's key and a provider's parsed value meet.
 */
class VariantKeyTest {

    @Test
    void anIntRendersItsCanonicalForm() {
        assertThat(VariantKey.ofInt(7)).isEqualTo("7");
    }

    @Test
    void aLongRendersItsCanonicalForm() {
        assertThat(VariantKey.ofLong(50_000L)).isEqualTo("50000");
    }

    @Test
    void aDoubleRendersItsCanonicalForm() {
        assertThat(VariantKey.ofDouble(0.15)).isEqualTo("0.15");
    }

    @Test
    void aBooleanRendersItsCanonicalForm() {
        assertThat(VariantKey.ofBoolean(true)).isEqualTo("true");
    }

    @Test
    void aStringRendersItsCanonicalForm() {
        assertThat(VariantKey.ofString("STREAMLINED")).isEqualTo("STREAMLINED");
    }
}
