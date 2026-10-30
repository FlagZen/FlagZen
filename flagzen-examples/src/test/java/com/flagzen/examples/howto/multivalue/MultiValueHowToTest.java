package com.flagzen.examples.howto.multivalue;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/multi-value-variants.md. */
class MultiValueHowToTest {

    private final Map<String, String> flags = new ConcurrentHashMap<>();
    private final FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
    private final FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));

    @Test
    void arrayValuesShareOneVariant() {
        flags.put("howto-mv-checkout-flow", "CLASSIC");
        assertThat(dispatcher.resolve(CheckoutFlow.class).execute()).isEqualTo("classic");

        flags.put("howto-mv-checkout-flow", "LEGACY");
        assertThat(dispatcher.resolve(CheckoutFlow.class).execute()).isEqualTo("classic");

        flags.put("howto-mv-checkout-flow", "STREAMLINED");
        assertThat(dispatcher.resolve(CheckoutFlow.class).execute()).isEqualTo("streamlined");
    }

    @Test
    void intArrayValuesShareOneVariant() {
        for (String value : new String[] {"3", "5", "7"}) {
            flags.put("howto-mv-retry-level", value);
            assertThat(dispatcher.resolve(RetryStrategy.class).getMaxRetries()).isEqualTo(3);
        }
    }

    @Test
    void repeatedAnnotationIsEquivalent() {
        flags.put("howto-mv-repeated-checkout-flow", "LEGACY");

        var flow = dispatcher.resolve(com.flagzen.examples.howto.multivalue.repeated.CheckoutFlow.class);

        assertThat(flow.execute()).isEqualTo("classic");
    }
}
