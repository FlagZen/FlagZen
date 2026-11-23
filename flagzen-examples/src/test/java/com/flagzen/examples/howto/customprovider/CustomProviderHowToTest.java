package com.flagzen.examples.howto.customprovider;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagContext;
import com.flagzen.FlagZen;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/custom-provider.md. */
class CustomProviderHowToTest {

    private final CustomFlagProvider custom = new CustomFlagProvider();

    @Test
    void step4DispatchesBasedOnTheProvidersFlags() {
        custom.store.put("howto-custom-checkout-flow", "EXPRESS");
        FlagProvider provider = custom;
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class);

        assertThat(flow.execute()).isEqualTo("express");
    }

    @Test
    void step2TypedOverridesAreUsedForTypedFeatures() {
        custom.store.put("howto-custom-retries", "3");
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(custom));

        assertThat(dispatcher.resolve(RetryStrategy.class).maxRetries()).isEqualTo(3);
    }

    @Test
    void step3ContextAwareMethodsReceiveTheScopedContext() {
        custom.store.put("howto-custom-checkout-flow", "NONE");
        custom.perUserStore.put("howto-custom-checkout-flow@user-7/enterprise", "EXPRESS");
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(custom));
        CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class);
        EvaluationContext context = EvaluationContext.builder()
                .targetingKey("user-7").attribute("plan", "enterprise").build();

        String result = FlagContext.run(context, flow::execute);

        assertThat(result).isEqualTo("express");
    }

    @Test
    void absentStringIsEmpty() {
        assertThat(custom.getString("missing")).isEmpty();
    }

    @Test
    void absentIntIsEmpty() {
        assertThat(custom.getInt("missing")).isEmpty();
    }

    @Test
    void absentBooleanIsEmpty() {
        assertThat(custom.getBoolean("missing")).isEmpty();
    }
}
