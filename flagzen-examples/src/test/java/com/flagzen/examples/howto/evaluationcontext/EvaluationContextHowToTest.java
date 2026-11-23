package com.flagzen.examples.howto.evaluationcontext;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagContext;
import com.flagzen.FlagZen;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/evaluation-context.md. */
class EvaluationContextHowToTest {

    private final FlagProvider provider = new MyFlagProvider();
    private final FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));

    @Test
    void step1BuildsAContextAndStep2PassesItToTheProvider() {
        EvaluationContext context = EvaluationContext.builder()
            .targetingKey("user-7291")
            .attribute("plan", "enterprise")
            .attribute("locale", "en-US")
            .attribute("country", "US")
            .build();

        Optional<String> value = provider.getString("howto-evalctx-checkout-flow", context);

        assertThat(context.targetingKey()).isEqualTo("user-7291");
        assertThat(context.attributes()).containsEntry("plan", "enterprise");
        assertThat(value).contains("PREMIUM");
    }

    /** The body of the controller in step 3, without the Spring MVC annotations. */
    private String checkout(CheckoutFlow checkoutFlow, String userId, String plan) {
        EvaluationContext context = EvaluationContext.builder()
            .targetingKey(userId)
            .attribute("plan", plan)
            .build();

        return FlagContext.run(context, () -> {
            // All flag resolutions within this block use the context
            return checkoutFlow.execute();
        });
    }

    @ParameterizedTest
    @CsvSource({
            "user-1, enterprise, premium",
            "user-2, free, standard"
    })
    void step3FlagContextRunScopesTheContextToTheBlock(String userId, String plan, String expected) {
        CheckoutFlow checkoutFlow = dispatcher.resolve(CheckoutFlow.class);

        String result = checkout(checkoutFlow, userId, plan);

        assertThat(result).isEqualTo(expected);
    }

    @Test
    void step3NoContextRemainsAfterTheBlock() {
        CheckoutFlow checkoutFlow = dispatcher.resolve(CheckoutFlow.class);
        checkout(checkoutFlow, "user-1", "enterprise");

        assertThat(FlagContext.current()).isNull();
    }

    @Test
    void step3DispatchOutsideTheBlockSeesNoContext() {
        CheckoutFlow checkoutFlow = dispatcher.resolve(CheckoutFlow.class);
        checkout(checkoutFlow, "user-1", "enterprise");

        assertThat(checkoutFlow.execute()).isEqualTo("standard");
    }

    @Test
    void step3ResolveWithContextIsAvailableOnTheDispatcher() {
        EvaluationContext enterprise = EvaluationContext.builder().attribute("plan", "enterprise").build();
        try {
            assertThat(dispatcher.resolve(CheckoutFlow.class, enterprise).execute()).isEqualTo("premium");
        } finally {
            FlagContext.clear();
        }
    }

    @Test
    void step6NestedContextReplacesTheOuterOneAndTheOuterOneComesBack() {
        EvaluationContext userContext = EvaluationContext.builder()
            .targetingKey("user-123")
            .attribute("plan", "enterprise")
            .build();

        EvaluationContext requestContext = EvaluationContext.builder()
            .targetingKey("request-456")
            .attribute("region", "eu")
            .build();

        FlagContext.run(userContext, () -> {
            assertThat(FlagContext.current()).isSameAs(userContext);

            FlagContext.run(requestContext, () -> {
                // replaced, not merged: no "plan" attribute here
                assertThat(FlagContext.current()).isSameAs(requestContext);
                assertThat(FlagContext.current().attributes()).doesNotContainKey("plan");
            });

            assertThat(FlagContext.current()).isSameAs(userContext);
        });
    }
}
