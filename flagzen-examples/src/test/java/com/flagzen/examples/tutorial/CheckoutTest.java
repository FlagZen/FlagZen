package com.flagzen.examples.tutorial;

import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.PinFlag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
class CheckoutTest {

    @Test
    @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
    void classicCheckoutChargesTax(CheckoutFlow checkout) {
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("CLASSIC");
        assertThat(result).contains("tax");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "STREAMLINED")
    void streamlinedCheckoutUsesQuickPath(CheckoutFlow checkout) {
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("STREAMLINED");
        assertThat(result).contains("saved address");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void premiumCheckoutAppliesDiscount(CheckoutFlow checkout) {
        String result = checkout.processCheckout(100.0);
        assertThat(result).contains("PREMIUM");
        assertThat(result).contains("loyalty discount");
    }
}
