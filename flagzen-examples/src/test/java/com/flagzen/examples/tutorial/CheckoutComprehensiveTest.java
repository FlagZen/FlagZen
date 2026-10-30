package com.flagzen.examples.tutorial;

import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.PinFlag;
import com.flagzen.test.TestFlagContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
class CheckoutComprehensiveTest {

    @Test
    @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
    void classicCheckoutFullFlow(CheckoutFlow checkout) {
        double cartTotal = 99.99;
        String result = checkout.processCheckout(cartTotal);

        assertThat(result)
            .contains("CLASSIC CHECKOUT")
            .contains("tax")
            .contains("$99.99")
            .contains("confirmation to email");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "STREAMLINED")
    void streamlinedCheckoutQuicker(CheckoutFlow checkout) {
        double cartTotal = 99.99;
        String result = checkout.processCheckout(cartTotal);

        assertThat(result)
            .contains("STREAMLINED CHECKOUT")
            .contains("saved address")
            .contains("One-click");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void premiumCheckoutHighValue(CheckoutFlow checkout) {
        double cartTotal = 99.99;
        String result = checkout.processCheckout(cartTotal);

        assertThat(result)
            .contains("PREMIUM CHECKOUT")
            .contains("loyalty discount")
            .contains("Free shipping");
    }

    @Test
    void multipleVariantsInOneTest(TestFlagContext context, CheckoutFlow checkout) {
        context.pin("checkout-flow", "CLASSIC");
        String classic = checkout.processCheckout(50.0);
        assertThat(classic).contains("CLASSIC");

        context.pin("checkout-flow", "PREMIUM");
        String premium = checkout.processCheckout(50.0);
        assertThat(premium).contains("PREMIUM");

        // Changing the flag changed the behavior
        assertThat(classic).doesNotContain("loyalty discount");
        assertThat(premium).contains("loyalty discount");
    }
}
