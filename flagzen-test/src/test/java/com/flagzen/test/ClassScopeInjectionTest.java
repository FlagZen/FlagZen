package com.flagzen.test;

import com.flagzen.UnmatchedVariantException;
import com.flagzen.test.fixtures.CheckoutFlow;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.api.extension.ExtendWith;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Class-scope injection: {@link TestFlagContext} and feature parameters reach
 * {@code @BeforeAll} methods and test-class constructors, filled from the class-level
 * {@link FlagSource} with the same {@code @Nested} enclosing walk as per-test resolution.
 * Method-level {@link PinFlag} and {@link FlagSource} still apply per test only.
 */
@ExtendWith(FlagZenExtension.class)
@FlagSource("flags-test.properties")
class ClassScopeInjectionTest {

    private static TestFlagContext beforeAllContext;
    private static CheckoutFlow beforeAllFlow;

    private final TestFlagContext constructorContext;
    private final CheckoutFlow constructorFlow;

    ClassScopeInjectionTest(TestFlagContext flags, CheckoutFlow flow) {
        this.constructorContext = flags;
        this.constructorFlow = flow;
    }

    @BeforeAll
    static void captureBeforeAll(TestFlagContext flags, CheckoutFlow flow) {
        beforeAllContext = flags;
        beforeAllFlow = flow;
    }

    @Test
    void beforeAllMethodReceivesClassLevelFeature() {
        assertThat(beforeAllFlow.execute()).isEqualTo("ClassicCheckout");
    }

    @Test
    void beforeAllMethodReceivesClassLevelContext() {
        assertThat(beforeAllContext).isNotNull();
        assertThat(beforeAllContext.resolve(CheckoutFlow.class).execute()).isEqualTo("ClassicCheckout");
    }

    @Test
    void constructorReceivesClassLevelContextAndFeature() {
        assertThat(constructorContext).isNotNull();
        assertThat(constructorFlow.execute()).isEqualTo("ClassicCheckout");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void methodLevelPinAppliesToTheTestParameter(CheckoutFlow flow) {
        assertThat(flow.execute()).isEqualTo("PremiumCheckout");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void methodLevelPinLeavesTheConstructorFeatureUntouched(CheckoutFlow flow) {
        assertThat(constructorFlow.execute()).isEqualTo("ClassicCheckout");
    }

    @Test
    @PinFlag(feature = "checkout-flow", variant = "PREMIUM")
    void methodLevelPinLeavesTheBeforeAllFeatureUntouched(CheckoutFlow flow) {
        assertThat(beforeAllFlow.execute()).isEqualTo("ClassicCheckout");
    }

    @Test
    @FlagSource("flags-premium.properties")
    void methodLevelSourceAppliesToTheTestParameter(CheckoutFlow flow) {
        assertThat(flow.execute()).isEqualTo("PremiumCheckout");
    }

    @Test
    @FlagSource("flags-premium.properties")
    void methodLevelSourceLeavesTheConstructorFeatureUntouched(CheckoutFlow flow) {
        assertThat(constructorFlow.execute()).isEqualTo("ClassicCheckout");
    }

    @Test
    void testParameterIsNotTheClassLevelContext(TestFlagContext perTest) {
        assertThat(perTest).isNotSameAs(constructorContext).isNotSameAs(beforeAllContext);
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    class InheritingNested {

        private TestFlagContext nestedBeforeAll;
        private final CheckoutFlow nestedConstructorFlow;

        InheritingNested(CheckoutFlow flow) {
            this.nestedConstructorFlow = flow;
        }

        @BeforeAll
        void capture(TestFlagContext flags) {
            nestedBeforeAll = flags;
        }

        @Test
        void inheritsEnclosingClassSourceAtClassScopeInBeforeAll() {
            assertThat(nestedBeforeAll.resolve(CheckoutFlow.class).execute()).isEqualTo("ClassicCheckout");
        }

        @Test
        void inheritsEnclosingClassSourceAtClassScopeInTheConstructor() {
            assertThat(nestedConstructorFlow.execute()).isEqualTo("ClassicCheckout");
        }
    }

    @Nested
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    @FlagSource("flags-premium.properties")
    class OverridingNested {

        private TestFlagContext nestedBeforeAll;
        private final CheckoutFlow nestedConstructorFlow;

        OverridingNested(CheckoutFlow flow) {
            this.nestedConstructorFlow = flow;
        }

        @BeforeAll
        void capture(TestFlagContext flags) {
            nestedBeforeAll = flags;
        }

        @Test
        void ownSourceWinsAtClassScopeInBeforeAll() {
            assertThat(nestedBeforeAll.resolve(CheckoutFlow.class).execute()).isEqualTo("PremiumCheckout");
        }

        @Test
        void ownSourceWinsAtClassScopeInTheConstructor() {
            assertThat(nestedConstructorFlow.execute()).isEqualTo("PremiumCheckout");
        }
    }

    @ExtendWith(FlagZenExtension.class)
    static class StandaloneStaticNested {

        private static CheckoutFlow beforeAllFlow;

        @BeforeAll
        static void capture(CheckoutFlow flow) {
            beforeAllFlow = flow;
        }

        @Test
        void doesNotInheritTheEnclosingClassSourceAtClassScope() {
            assertThatThrownBy(beforeAllFlow::execute).isInstanceOf(UnmatchedVariantException.class);
        }
    }

    @ExtendWith(FlagZenExtension.class)
    @FlagSource("flags-premium.properties")
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    static class PerClassLifecycle {

        private final TestFlagContext constructorContext;
        private TestFlagContext beforeAllContext;

        PerClassLifecycle(TestFlagContext flags) {
            this.constructorContext = flags;
        }

        @BeforeAll
        void capture(TestFlagContext flags) {
            beforeAllContext = flags;
        }

        @Test
        void firstTestSeesTheClassSourceInBeforeAll() {
            assertThat(beforeAllContext.resolve(CheckoutFlow.class).execute()).isEqualTo("PremiumCheckout");
        }

        @Test
        void firstTestSeesTheClassSourceInTheConstructor() {
            assertThat(constructorContext.resolve(CheckoutFlow.class).execute()).isEqualTo("PremiumCheckout");
        }

        @Test
        @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
        void pinInOneTestAppliesToThePinnedParameter(CheckoutFlow pinned) {
            assertThat(pinned.execute()).isEqualTo("ClassicCheckout");
        }

        @Test
        @PinFlag(feature = "checkout-flow", variant = "CLASSIC")
        void pinInOneTestDoesNotChangeTheClassContext(CheckoutFlow pinned) {
            assertThat(beforeAllContext.resolve(CheckoutFlow.class).execute()).isEqualTo("PremiumCheckout");
        }
    }
}
