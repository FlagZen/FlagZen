package com.flagzen.examples.howto.multivalue;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/multi-value-variants.md. */
class MultiValueHowToTest {

    private final Map<String, String> flags = new ConcurrentHashMap<>();
    private final FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
    private final FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));

    @ParameterizedTest
    @CsvSource({
            "CLASSIC, classic",
            "LEGACY, classic",
            "STREAMLINED, streamlined"
    })
    void arrayValuesShareOneVariant(String flagValue, String expected) {
        flags.put("howto-mv-checkout-flow", flagValue);

        String executed = dispatcher.resolve(CheckoutFlow.class).execute();

        assertThat(executed).isEqualTo(expected);
    }

    @ParameterizedTest
    @ValueSource(strings = {"3", "5", "7"})
    void intArrayValuesShareOneVariant(String value) {
        flags.put("howto-mv-retry-level", value);

        int maxRetries = dispatcher.resolve(RetryStrategy.class).getMaxRetries();

        assertThat(maxRetries).isEqualTo(3);
    }

    @Test
    void repeatedAnnotationIsEquivalent() {
        flags.put("howto-mv-repeated-checkout-flow", "LEGACY");

        var flow = dispatcher.resolve(com.flagzen.examples.howto.multivalue.repeated.CheckoutFlow.class);

        assertThat(flow.execute()).isEqualTo("classic");
    }
}
