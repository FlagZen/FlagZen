package com.flagzen.examples.tutorial;

import com.flagzen.test.FlagZenExtension;
import com.flagzen.test.TestFlagContext;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
class AllVariantsTest {

    @ParameterizedTest(name = "{0}")
    @ValueSource(strings = {"CLASSIC", "STREAMLINED", "PREMIUM"})
    void allVariantsWork(String variantName, TestFlagContext context, CheckoutFlow checkout) {
        context.pin("checkout-flow", variantName);

        String result = checkout.processCheckout(100.0);
        assertThat(result).startsWith(variantName);
    }
}
