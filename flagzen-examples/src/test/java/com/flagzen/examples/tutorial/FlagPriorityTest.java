package com.flagzen.examples.tutorial;

import com.flagzen.test.FlagSource;
import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.PinFlag;
import com.flagzen.test.TestFlagContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
@FlagSource("tutorial/classic-checkout.properties")
class FlagPriorityTest {

    @Test
    void flagSourceIsActive(CheckoutFlow checkout) {
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("CLASSIC");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void pinFlagOverridesFlagSource(CheckoutFlow checkout) {
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("PREMIUM");
        assertThat(result).doesNotContain("CLASSIC");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "STREAMLINED")
    void contextPinOverridesAll(TestFlagContext context, CheckoutFlow checkout) {
        // A pin made inside the test runs last, so it wins
        context.pin("checkout-flow", "PREMIUM");

        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("PREMIUM");
        assertThat(result).doesNotContain("STREAMLINED");
    }
}
