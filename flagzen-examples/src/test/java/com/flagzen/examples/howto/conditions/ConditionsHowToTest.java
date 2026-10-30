package com.flagzen.examples.howto.conditions;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/conditions.md. */
class ConditionsHowToTest {

    private final Map<String, String> flags = new ConcurrentHashMap<>();
    private final FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
    private final FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));

    @Test
    void dispatchOrderMatchesTheDocumentedWalkthrough() {
        flags.put("howto-cond-max-retries", "3");
        assertThat(dispatcher.resolve(RetryStrategy.class).execute()).isEqualTo("retry up to 3 times");

        flags.put("howto-cond-max-retries", "10");
        assertThat(dispatcher.resolve(RetryStrategy.class).execute()).isEqualTo("retry aggressively");

        flags.put("howto-cond-max-retries", "5");
        assertThat(dispatcher.resolve(RetryStrategy.class).execute()).isEqualTo("standard retry logic");
    }

    @Test
    void runtimeStepDispatchesToAggressiveRetry() {
        flags.put("howto-cond-max-retries", "10");

        RetryStrategy strategy = dispatcher.resolve(RetryStrategy.class);

        assertThat(strategy.execute()).isEqualTo("retry aggressively");
    }

    @Test
    void notMatchesActivatesWhenThePredicateIsFalse() {
        flags.put("howto-cond-batch-size", "10");
        assertThat(dispatcher.resolve(BatchSize.class).mode()).isEqualTo("large batch");

        flags.put("howto-cond-batch-size", "9");
        assertThat(dispatcher.resolve(BatchSize.class).mode()).isEqualTo("small batch");
    }

    @Test
    void exactMatchAndConditionCoexist() {
        flags.put("howto-cond-pricing-tier", "0");
        assertThat(dispatcher.resolve(PricingStrategy.class).calculate()).isEqualTo("free");

        flags.put("howto-cond-pricing-tier", "1000");
        assertThat(dispatcher.resolve(PricingStrategy.class).calculate()).isEqualTo("enterprise");

        flags.put("howto-cond-pricing-tier", "5");
        assertThat(dispatcher.resolve(PricingStrategy.class).calculate()).isEqualTo("standard");
    }

    @Test
    void stringPredicateDispatch() {
        flags.put("howto-cond-plan-id", "free");
        assertThat(dispatcher.resolve(PlanFeature.class).dashboard()).isEqualTo("free dashboard");

        flags.put("howto-cond-plan-id", "enterprise-gold");
        assertThat(dispatcher.resolve(PlanFeature.class).dashboard()).isEqualTo("enterprise dashboard");

        flags.put("howto-cond-plan-id", "basic");
        assertThat(dispatcher.resolve(PlanFeature.class).dashboard()).isEqualTo("standard dashboard");
    }
}
