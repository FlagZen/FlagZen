package com.flagzen.examples.howto.togglz;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.FlagProvider;
import com.flagzen.togglz.TogglzFlagProvider;
import org.junit.jupiter.api.Test;
import org.togglz.core.manager.FeatureManager;
import org.togglz.core.manager.FeatureManagerBuilder;
import org.togglz.core.repository.FeatureState;
import org.togglz.core.repository.mem.InMemoryStateRepository;
import org.togglz.core.user.NoOpUserProvider;

import java.util.Optional;
import java.util.OptionalInt;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/togglz.md against a real Togglz FeatureManager. */
class TogglzHowToTest {

    private final FeatureManager featureManager = new FeatureManagerBuilder()
            .featureEnum(MyFeatures.class)
            .stateRepository(new InMemoryStateRepository())
            .userProvider(new NoOpUserProvider())
            .build();

    @Test
    void step3And4BooleanFlagsResolveThroughIsActive() {
        FlagProvider provider = TogglzFlagProvider.create(featureManager);
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        DarkMode darkMode = dispatcher.resolve(DarkMode.class);

        featureManager.setFeatureState(new FeatureState(MyFeatures.DARK_MODE, true));
        Optional<Boolean> enabled = provider.getBoolean("DARK_MODE");

        assertThat(enabled).contains(true);
        assertThat(darkMode.theme()).isEqualTo("dark");
        assertThat(provider.getBoolean("dark_mode")).contains(true);
        assertThat(provider.getBoolean("Dark_Mode")).contains(true);

        featureManager.setFeatureState(new FeatureState(MyFeatures.DARK_MODE, false));
        assertThat(darkMode.theme()).isEqualTo("light");
        assertThat(provider.getBoolean("no_such_feature")).isEmpty();
    }

    @Test
    void step5StringValuesViaStrategyParameters() {
        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        FeatureState state = new FeatureState(MyFeatures.CHECKOUT_FLOW, true);
        state.setParameter("value", "PREMIUM");
        featureManager.setFeatureState(state);

        Optional<String> variant = provider.getString("CHECKOUT_FLOW");
        assertThat(variant).contains("PREMIUM");

        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        assertThat(dispatcher.resolve(CheckoutFlow.class).execute()).isEqualTo("premium");
    }

    @Test
    void withoutAValueParameterAnActiveFeatureServesTrueAndADisabledOneServesNothing() {
        FlagProvider provider = TogglzFlagProvider.create(featureManager);

        featureManager.setFeatureState(new FeatureState(MyFeatures.CHECKOUT_FLOW, true));
        assertThat(provider.getString("CHECKOUT_FLOW")).contains("true");

        featureManager.setFeatureState(new FeatureState(MyFeatures.CHECKOUT_FLOW, false));
        assertThat(provider.getString("CHECKOUT_FLOW")).isEmpty();
    }

    @Test
    void aDisabledFeatureServesNoValueEvenWithAValueParameter() {
        FlagProvider provider = TogglzFlagProvider.create(featureManager);
        FeatureState state = new FeatureState(MyFeatures.CHECKOUT_FLOW, false);
        state.setParameter("value", "PREMIUM");
        featureManager.setFeatureState(state);

        assertThat(provider.getString("CHECKOUT_FLOW")).isEmpty();
        assertThat(provider.getInt("CHECKOUT_FLOW")).isEmpty();
    }

    @Test
    void step6NumericValuesAreParsedFromTheValueParameter() {
        FlagProvider provider = TogglzFlagProvider.create(featureManager);
        FeatureState state = new FeatureState(MyFeatures.CHECKOUT_FLOW, true);

        state.setParameter("value", "42");
        featureManager.setFeatureState(state);

        OptionalInt retries = provider.getInt("CHECKOUT_FLOW");
        assertThat(retries).hasValue(42);
    }

    @Test
    void contextIsIgnored() {
        FlagProvider provider = TogglzFlagProvider.create(featureManager);
        featureManager.setFeatureState(new FeatureState(MyFeatures.DARK_MODE, true));
        EvaluationContext context = EvaluationContext.builder().targetingKey("u").build();

        assertThat(provider.getBoolean("DARK_MODE", context)).contains(true);
    }
}
