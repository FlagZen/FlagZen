package com.flagzen.internal;

import com.flagzen.FeatureType;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Unit tests for startup's canonical-key check of contributed variant keys. */
class CanonicalVariantKeyTest {

    @ParameterizedTest
    @CsvSource({
            "INT,01,1",
            "LONG,007,7",
            "DOUBLE,1e2,100.0",
            "STRING,any text,any text"
    })
    void aParseableButNonCanonicalKeyMapsToItsCanonicalForm(FeatureType type, String key, String canonicalForm) {
        assertThat(CanonicalVariantKey.canonicalFormOf(type, key)).contains(canonicalForm);
    }

    @ParameterizedTest
    @CsvSource({
            "INT,PREMIUM",
            "LONG,9L",
            "DOUBLE,half",
            "BOOLEAN,yes",
            "BOOLEAN,TRUE",
            "INT,"
    })
    void aKeyTheTypeCannotHoldHasNoCanonicalForm(FeatureType type, String key) {
        assertThat(CanonicalVariantKey.canonicalFormOf(type, key)).isEmpty();
    }

    @ParameterizedTest
    @CsvSource({
            "INT,1,true",
            "INT,01,false",
            "INT,PREMIUM,false",
            "BOOLEAN,false,true",
            "DOUBLE,0.50,false",
            "STRING,0.50,true"
    })
    void onlyTheCanonicalFormItselfIsCanonical(FeatureType type, String key, boolean canonical) {
        assertThat(CanonicalVariantKey.isCanonical(type, key)).isEqualTo(canonical);
    }
}
