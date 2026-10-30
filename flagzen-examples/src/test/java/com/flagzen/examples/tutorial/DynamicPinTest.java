package com.flagzen.examples.tutorial;

import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.TestFlagContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
class DynamicPinTest {

    @Test
    void changeVariantWithinTest(TestFlagContext context, CheckoutFlow checkout) {
        // No @PinFlag and no @FlagSource: the provider starts empty.
        // Pin the flag programmatically on the injected context.
        context.pin("checkout-flow", "CLASSIC");
        String classic = checkout.processCheckout(100.0);
        assertThat(classic).contains("CLASSIC");

        context.pin("checkout-flow", "PREMIUM");
        String premium = checkout.processCheckout(100.0);
        assertThat(premium).contains("PREMIUM");

        // The same checkout proxy routed to two implementations
        // because the pinned value changed between the calls.
    }
}
