package com.flagzen.examples.howto.openfeature;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.openfeature.OpenFeatureFlagProvider;
import com.flagzen.spi.FlagProvider;
import dev.openfeature.sdk.Client;
import dev.openfeature.sdk.OpenFeatureAPI;
import dev.openfeature.sdk.providers.memory.Flag;
import dev.openfeature.sdk.providers.memory.InMemoryProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/openfeature.md against the SDK's in-memory provider. */
class OpenFeatureHowToTest {

    private final OpenFeatureAPI api = OpenFeatureAPI.getInstance();

    @AfterEach
    void shutdown() {
        api.shutdown();
    }

    private InMemoryProvider backend() {
        Flag<String> checkout = Flag.<String>builder()
                .variant("premium", "PREMIUM")
                .variant("standard", "STANDARD")
                .defaultVariant("standard")
                .contextEvaluator((flag, ctx) -> {
                    var plan = ctx.getValue("plan");
                    return plan != null && "enterprise".equals(plan.asString()) ? "PREMIUM" : "STANDARD";
                })
                .build();
        return new InMemoryProvider(Map.of("howto-of-checkout-flow", checkout, "checkout-flow", checkout));
    }

    @Test
    void step3BridgesTheDefaultClient() {
        api.setProviderAndWait(backend());

        Client client = api.getClient();
        FlagProvider provider = OpenFeatureFlagProvider.create(client);
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class);

        assertThat(flow.execute()).isEqualTo("standard");
    }

    @Test
    void step4NamedClient() {
        api.setProviderAndWait("payments", backend());

        Client paymentsClient = OpenFeatureAPI.getInstance().getClient("payments");
        FlagProvider provider = OpenFeatureFlagProvider.create(paymentsClient);

        assertThat(provider.getString("checkout-flow")).contains("STANDARD");
    }

    @Test
    void step5ContextMapsToTheOpenFeatureContext() {
        api.setProviderAndWait(backend());
        Client client = api.getClient();

        EvaluationContext context = EvaluationContext.builder()
            .targetingKey("user-7291")
            .attribute("plan", "enterprise")
            .build();

        FlagProvider provider = OpenFeatureFlagProvider.create(client);
        Optional<String> value = provider.getString("checkout-flow", context);

        assertThat(value).contains("PREMIUM");
    }

    @Test
    void createWithoutArgumentsUsesTheDefaultClient() {
        api.setProviderAndWait(backend());

        assertThat(OpenFeatureFlagProvider.create().getString("checkout-flow")).contains("STANDARD");
    }
}
