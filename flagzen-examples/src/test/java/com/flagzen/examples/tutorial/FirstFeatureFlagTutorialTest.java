package com.flagzen.examples.tutorial;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.internal.InMemoryFlagProvider;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** Mirrors the samples in docs/site/tutorials/first-feature-flag.md. */
class FirstFeatureFlagTutorialTest {

    @Test
    void step6and8_eachVariantProducesTheDocumentedOutput() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        CheckoutFlow checkout = dispatcher.resolve(CheckoutFlow.class);
        double cartTotal = 100.00;

        provider.set("checkout-flow", "CLASSIC");
        assertThat(checkout.processCheckout(cartTotal)).isEqualTo(
            "CLASSIC CHECKOUT: Cart $100.0 + tax $8.00 = Total $108.00 | Sent confirmation to email");

        provider.set("checkout-flow", "STREAMLINED");
        assertThat(checkout.processCheckout(cartTotal)).isEqualTo(
            "STREAMLINED CHECKOUT: Cart $100.0 + tax $8.00 = Total $108.00 | Using saved address | One-click approval");

        provider.set("checkout-flow", "PREMIUM");
        assertThat(checkout.processCheckout(cartTotal)).isEqualTo(
            "PREMIUM CHECKOUT: Cart $100.0 - loyalty discount $10.00 = Total $90.00 | Free shipping | Concierge support available");

        provider.set("checkout-flow", "EXPRESS");
        assertThat(checkout.processCheckout(cartTotal)).startsWith("EXPRESS CHECKOUT: Cart $100.0");
    }
}
