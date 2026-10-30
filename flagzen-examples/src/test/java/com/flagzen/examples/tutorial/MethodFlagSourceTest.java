package com.flagzen.examples.tutorial;

import com.flagzen.test.FlagSource;
import com.flagzen.test.FlagZenExtension;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import static org.assertj.core.api.Assertions.assertThat;

@ExtendWith(FlagZenExtension.class)
@FlagSource("tutorial/classic-checkout.properties")
class MethodFlagSourceTest {

    @Test
    void classFileApplies(CheckoutFlow checkout) {
        assertThat(checkout.processCheckout(100.0)).contains("CLASSIC");
    }

    @Test
    @FlagSource("tutorial/premium-checkout.properties")
    void methodFileReplacesClassFile(CheckoutFlow checkout) {
        assertThat(checkout.processCheckout(100.0)).contains("PREMIUM");
    }

    @Nested
    class WithoutOwnFlagSource {

        @Test
        void enclosingClassFileApplies(CheckoutFlow checkout) {
            assertThat(checkout.processCheckout(100.0)).contains("CLASSIC");
        }
    }
}
