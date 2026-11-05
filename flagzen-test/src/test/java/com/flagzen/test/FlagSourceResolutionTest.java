package com.flagzen.test;

import com.flagzen.UnmatchedVariantException;
import com.flagzen.test.fixtures.CheckoutFlow;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Resolution order of {@link FlagSource}: test method, then the nearest annotated
 * class walking outward through {@code @Nested} enclosing classes, then none. A static
 * nested class is a test class of its own and does not inherit.
 */
@ExtendWith(FlagZenExtension.class)
@FlagSource("flags-test.properties")
class FlagSourceResolutionTest {

    @Test
    void classLevelSourceApplies(CheckoutFlow flow) {
        assertThat(flow.execute()).isEqualTo("ClassicCheckout");
    }

    @Test
    @FlagSource("flags-premium.properties")
    void methodLevelSourceOverridesClassLevel(CheckoutFlow flow) {
        assertThat(flow.execute()).isEqualTo("PremiumCheckout");
    }

    @Test
    @FlagSource("flags-premium.properties")
    @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
    void pinFlagStillBeatsMethodLevelSource(CheckoutFlow flow) {
        assertThat(flow.execute()).isEqualTo("ClassicCheckout");
    }

    @Nested
    class InheritingNested {

        @Test
        void inheritsEnclosingClassSource(CheckoutFlow flow) {
            assertThat(flow.execute()).isEqualTo("ClassicCheckout");
        }

        @Test
        @FlagSource("flags-premium.properties")
        void methodLevelSourceWinsInsideNested(CheckoutFlow flow) {
            assertThat(flow.execute()).isEqualTo("PremiumCheckout");
        }

        @Nested
        class DeeplyNested {

            @Test
            void inheritsFromOutermostClass(CheckoutFlow flow) {
                assertThat(flow.execute()).isEqualTo("ClassicCheckout");
            }
        }
    }

    @Nested
    @FlagSource("flags-premium.properties")
    class OverridingNested {

        @Test
        void ownSourceOverridesEnclosingClass(CheckoutFlow flow) {
            assertThat(flow.execute()).isEqualTo("PremiumCheckout");
        }

        @Nested
        class NestedUnderOverride {

            @Test
            void nearestAnnotatedClassWins(CheckoutFlow flow) {
                assertThat(flow.execute()).isEqualTo("PremiumCheckout");
            }
        }
    }

    @ExtendWith(FlagZenExtension.class)
    static class StandaloneStaticNested {

        @Test
        void doesNotInheritTheEnclosingClassSource(CheckoutFlow flow) {
            assertThatThrownBy(flow::execute).isInstanceOf(UnmatchedVariantException.class);
        }
    }
}
