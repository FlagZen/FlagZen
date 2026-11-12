package com.flagzen.internal;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.acceptance.fixtures.CheckoutFlow;
import com.flagzen.spi.ContextAccessor;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Accessor failure policy: an accessor that misbehaves is a programmer error, and it
 * surfaces from the feature call instead of being masked by a lower-precedence context.
 */
class ContextAccessorFailureTest {

    private final InMemoryFlagProvider provider = new InMemoryFlagProvider();

    ContextAccessorFailureTest() {
        provider.set("checkout-flow", "CLASSIC");
    }

    @Test
    void anExceptionThrownByAnAccessorPropagatesOutOfTheFeatureCall() {
        IllegalStateException failure = new IllegalStateException("no request bound");
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider,
                EvaluationContext.builder().targetingKey("default-user").build(),
                new ThrowingAccessor(failure));
        CheckoutFlow proxy = dispatcher.resolve(CheckoutFlow.class);

        assertThatThrownBy(proxy::execute).isSameAs(failure);
    }

    @Test
    void anAccessorReturningANullOptionalFailsFastNamingTheAccessorClass() {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider, new NullReturningAccessor());
        CheckoutFlow proxy = dispatcher.resolve(CheckoutFlow.class);

        assertThatThrownBy(proxy::execute)
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining(NullReturningAccessor.class.getName())
                .hasMessageContaining("Optional.empty()");
    }

    @Test
    void aBoundProxyNeverConsultsTheMisbehavingAccessor() {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider, new NullReturningAccessor());
        CheckoutFlow bound = dispatcher.resolve(CheckoutFlow.class,
                EvaluationContext.builder().targetingKey("explicit-user").build());

        assertThat(bound.execute()).isEqualTo("ClassicCheckout");
    }

    private static final class ThrowingAccessor implements ContextAccessor {
        private final RuntimeException failure;

        ThrowingAccessor(RuntimeException failure) {
            this.failure = failure;
        }

        @Override
        public Optional<EvaluationContext> getContext() {
            throw failure;
        }

        @Override
        public int priority() {
            return 0;
        }
    }

    private static final class NullReturningAccessor implements ContextAccessor {
        @Override
        @SuppressWarnings("OptionalAssignedToNull")
        public Optional<EvaluationContext> getContext() {
            return null;
        }

        @Override
        public int priority() {
            return 0;
        }
    }
}
