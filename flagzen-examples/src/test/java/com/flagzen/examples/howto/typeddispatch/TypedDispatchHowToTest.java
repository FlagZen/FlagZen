package com.flagzen.examples.howto.typeddispatch;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.examples.howto.typed.Discount;
import com.flagzen.examples.howto.typed.RetryStrategy;
import com.flagzen.examples.howto.typed.Surcharge;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Backs the samples of docs/site/how-to/typed-dispatch.md. */
class TypedDispatchHowToTest {

    private final Map<String, String> flags = new ConcurrentHashMap<>();
    private final FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
    private final FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));

    @Test
    void intFlagIsParsedFromItsStringForm() {
        flags.put("howto-typed-max-retries", "10");

        RetryStrategy strategy = dispatcher.resolve(RetryStrategy.class);

        assertThat(strategy.getMaxRetries()).isEqualTo(10);
    }

    @Test
    void doubleVariantWithoutOrderMatchesTheExactValue() {
        flags.put("howto-typed-discount-rate", "0.15");
        Discount discount = dispatcher.resolve(Discount.class);

        assertThat(discount.rate()).isEqualTo(0.15);
    }

    @Test
    void doubleVariantWithoutOrderRejectsANearbyValue() {
        flags.put("howto-typed-discount-rate", "0.14");

        assertThatThrownBy(() -> dispatcher.resolve(Discount.class).rate())
                .isInstanceOf(UnmatchedVariantException.class);
    }

    @Test
    void zeroMatchesThePositiveZeroVariant() {
        flags.put("howto-typed-surcharge", "0.0");

        assertThat(dispatcher.resolve(Surcharge.class).rate()).isEqualTo(0.0);
    }

    @Test
    void negativeZeroIsADifferentKeyThanZero() {
        flags.put("howto-typed-surcharge", "-0.0");

        assertThatThrownBy(() -> dispatcher.resolve(Surcharge.class).rate())
                .isInstanceOf(UnmatchedVariantException.class);
    }

    @Test
    void doubleVariantWithOrderHonoursDelta() {
        flags.put("howto-typed-ordered-discount-rate", "0.14");

        var discount = dispatcher.resolve(com.flagzen.examples.howto.typed.ordered.Discount.class);

        assertThat(discount.rate()).isEqualTo(0.15);
    }
}
