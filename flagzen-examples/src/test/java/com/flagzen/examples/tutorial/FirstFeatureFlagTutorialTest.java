package com.flagzen.examples.tutorial;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.internal.InMemoryFlagProvider;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** Mirrors the samples in docs/site/tutorials/first-feature-flag.md. */
class FirstFeatureFlagTutorialTest {

    private static String checkoutWith(String variant) {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", variant);
        FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        CheckoutFlow checkout = dispatcher.resolve(CheckoutFlow.class);

        return checkout.processCheckout(100.00);
    }

    @Test
    void step6and8_classicProducesTheDocumentedOutput() {
        assertThat(checkoutWith("CLASSIC")).isEqualTo(
            "CLASSIC CHECKOUT: Cart $100.0 + tax $8.00 = Total $108.00 | Sent confirmation to email");
    }

    @Test
    void step6and8_streamlinedProducesTheDocumentedOutput() {
        assertThat(checkoutWith("STREAMLINED")).isEqualTo(
            "STREAMLINED CHECKOUT: Cart $100.0 + tax $8.00 = Total $108.00 | Using saved address | One-click approval");
    }

    @Test
    void step6and8_premiumProducesTheDocumentedOutput() {
        assertThat(checkoutWith("PREMIUM")).isEqualTo(
            "PREMIUM CHECKOUT: Cart $100.0 - loyalty discount $10.00 = Total $90.00 | Free shipping | Concierge support available");
    }

    @Test
    void step6and8_expressProducesTheDocumentedOutput() {
        assertThat(checkoutWith("EXPRESS")).startsWith("EXPRESS CHECKOUT: Cart $100.0");
    }
}
