package com.flagzen.examples.tutorial;

import com.flagzen.test.FlagSource;
import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.PinFlag;
import com.flagzen.test.TestFlagContext;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** Mirrors the samples in docs/site/reference/testing-api.md. */
@ExtendWith(FlagZenExtension.class)
@FlagSource("tutorial/test-flags.properties")
class TestingApiReferenceTest {

    @Test
    void featureTypesAreDiscovered(CheckoutFlow flow) {
        assertNotNull(flow);
    }

    @Test
    void flagSourceValuesApply(CheckoutFlow flow, DarkMode theme) {
        assertThat(flow.processCheckout(100.0)).startsWith("CLASSIC");
        assertEquals("dark", theme.theme());
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    @PinFlag(feature = "dark-mode", variant = "false")
    void multiplePins(CheckoutFlow flow, DarkMode theme) {
        assertThat(flow.processCheckout(100.0)).startsWith("PREMIUM");
        assertEquals("light", theme.theme());
    }

    @Test
    void injectedContext(TestFlagContext context) {
        context.pin("checkout-flow", "STREAMLINED");
        CheckoutFlow flow = context.resolve(CheckoutFlow.class);
        assertThat(flow.processCheckout(100.0)).startsWith("STREAMLINED");
    }

    @Test
    void standaloneContext() {
        TestFlagContext context = TestFlagContext.create();
        context.pin("checkout-flow", "CLASSIC");
        context.pin("dark-mode", "true");
        context.pin("max-retries", "5");

        CheckoutFlow flow = context.resolve(CheckoutFlow.class);
        assertThat(flow.processCheckout(100.0)).startsWith("CLASSIC");
    }

    @Test
    void contextFromProperties() {
        TestFlagContext context = TestFlagContext.createFromProperties("tutorial/test-flags.properties");
        CheckoutFlow flow = context.resolve(CheckoutFlow.class);
        assertThat(flow.processCheckout(100.0)).startsWith("CLASSIC");
    }
}
