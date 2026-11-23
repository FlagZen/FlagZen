package com.flagzen.examples;

import com.flagzen.EvaluationContext;
import com.flagzen.FlagContext;
import com.flagzen.FlagZen;
import com.flagzen.examples.composition.Checkout;
import com.flagzen.examples.composition.Features;
import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

/** A variant of one feature that uses another feature (plain Java). */
class CompositionExampleTest {

    private final Map<String, String> flags = new ConcurrentHashMap<>();
    private final List<DispatchEvent> events = new CopyOnWriteArrayList<>();
    private Checkout checkout;

    @BeforeEach
    void installDispatcher() {
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        var dispatcher = FlagZen.dispatcher(c -> c.provider(provider).hook(events::add));
        Features.use(dispatcher);
        checkout = dispatcher.resolve(Checkout.class);
    }

    @Test
    void outerClassicVariantUsesNoInnerFeature() {
        assertThat(checkout.pay(100)).isEqualTo("classic: invoice for 100");
    }

    @Test
    void switchingOnlyTheOuterFlagToExpressChargesTheCard() {
        flags.put("checkout", "EXPRESS");

        assertThat(checkout.pay(100)).isEqualTo("express: card charged 100");
    }

    @Test
    void switchingTheInnerFlagToWalletChargesTheWallet() {
        flags.put("checkout", "EXPRESS");
        flags.put("payment-gateway", "WALLET");

        assertThat(checkout.pay(100)).isEqualTo("express: wallet charged 100");
    }

    @Test
    void innerFeatureSeesTheOuterEvaluationContext() {
        FlagProvider provider = new FlagProvider() {
            @Override
            public Optional<String> getString(String key) {
                return Optional.empty();
            }

            @Override
            public Optional<String> getString(String key, EvaluationContext context) {
                boolean beta = context.targetingKey().equals("beta-user");
                return Optional.of(key.equals("checkout") ? "EXPRESS" : beta ? "WALLET" : "CARD");
            }
        };
        var dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        Features.use(dispatcher);
        Checkout targeted = dispatcher.resolve(Checkout.class);

        String beta = FlagContext.run(EvaluationContext.builder().targetingKey("beta-user").build(), () -> targeted.pay(5));
        String other = FlagContext.run(EvaluationContext.builder().targetingKey("someone-else").build(), () -> targeted.pay(5));

        assertThat(beta).isEqualTo("express: wallet charged 5");
        assertThat(other).isEqualTo("express: card charged 5");
    }

    @Test
    void hooksObserveBothDispatchesOuterFirst() {
        flags.put("checkout", "EXPRESS");

        checkout.pay(1);

        assertThat(events).extracting(DispatchEvent::featureKey, DispatchEvent::outcome).containsExactly(
                tuple("checkout", DispatchOutcome.RESOLVED),
                tuple("payment-gateway", DispatchOutcome.DEFAULT_VARIANT));
    }
}
