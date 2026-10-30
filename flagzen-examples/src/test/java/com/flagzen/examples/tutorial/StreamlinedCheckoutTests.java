package com.flagzen.examples.tutorial;

import com.flagzen.test.FlagSource;
import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.PinFlag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
@FlagSource("tutorial/streamlined-checkout.properties")
class StreamlinedCheckoutTests {

    @Test
    void minimalCartWorks(CheckoutFlow checkout) {
        String result = checkout.processCheckout(1.0);
        assertThat(result).contains("STREAMLINED").contains("$1.0");
    }

    @Test
    void largeCartWorks(CheckoutFlow checkout) {
        String result = checkout.processCheckout(5000.0);
        assertThat(result).contains("STREAMLINED").contains("$5000");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void pinFlagOverridesFlagSource(CheckoutFlow checkout) {
        // This test uses PREMIUM, overriding the STREAMLINED value from the file
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("PREMIUM");
        assertThat(result).contains("loyalty discount");
    }
}
