package com.flagzen.examples.howto.conditions;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/conditions.md. */
class ConditionsHowToTest {

    private final Map<String, String> flags = new ConcurrentHashMap<>();
    private final FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
    private final FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));

    @ParameterizedTest
    @CsvSource({
            "3, retry up to 3 times",
            "10, retry aggressively",
            "5, standard retry logic"
    })
    void dispatchOrderMatchesTheDocumentedWalkthrough(String maxRetries, String expected) {
        flags.put("howto-cond-max-retries", maxRetries);

        String executed = dispatcher.resolve(RetryStrategy.class).execute();

        assertThat(executed).isEqualTo(expected);
    }

    @Test
    void runtimeStepDispatchesToAggressiveRetry() {
        flags.put("howto-cond-max-retries", "10");

        RetryStrategy strategy = dispatcher.resolve(RetryStrategy.class);

        assertThat(strategy.execute()).isEqualTo("retry aggressively");
    }

    @ParameterizedTest
    @CsvSource({
            "10, large batch",
            "9, small batch"
    })
    void notMatchesActivatesWhenThePredicateIsFalse(String batchSize, String expected) {
        flags.put("howto-cond-batch-size", batchSize);

        String mode = dispatcher.resolve(BatchSize.class).mode();

        assertThat(mode).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "0, free",
            "1000, enterprise",
            "5, standard"
    })
    void exactMatchAndConditionCoexist(String tier, String expected) {
        flags.put("howto-cond-pricing-tier", tier);

        String price = dispatcher.resolve(PricingStrategy.class).calculate();

        assertThat(price).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource({
            "free, free dashboard",
            "enterprise-gold, enterprise dashboard",
            "basic, standard dashboard"
    })
    void stringPredicateDispatch(String planId, String expected) {
        flags.put("howto-cond-plan-id", planId);

        String dashboard = dispatcher.resolve(PlanFeature.class).dashboard();

        assertThat(dashboard).isEqualTo(expected);
    }
}
