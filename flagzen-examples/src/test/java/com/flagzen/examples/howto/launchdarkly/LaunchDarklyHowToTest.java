package com.flagzen.examples.howto.launchdarkly;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.launchdarkly.LaunchDarklyFlagProvider;
import com.flagzen.spi.FlagProvider;
import com.launchdarkly.sdk.LDValue;
import com.launchdarkly.sdk.server.Components;
import com.launchdarkly.sdk.server.LDClient;
import com.launchdarkly.sdk.server.LDConfig;
import com.launchdarkly.sdk.server.integrations.TestData;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;

import static org.assertj.core.api.Assertions.assertThat;

/** Backs the samples of docs/site/how-to/launchdarkly.md against an in-process LDClient. */
class LaunchDarklyHowToTest {

    private TestData td;
    private LDClient ldClient;

    @BeforeEach
    void startClient() {
        td = TestData.dataSource();
        ldClient = new LDClient("sdk-test-key", new LDConfig.Builder()
                .dataSource(td)
                .events(Components.noEvents())
                .build());
    }

    @AfterEach
    void stopClient() throws Exception {
        ldClient.close();
    }

    /** Step 2 as written. It connects to LaunchDarkly, so the test only compiles it. */
    @SuppressWarnings("unused")
    private LDClient step2() {
        LDClient ldClient = new LDClient("sdk-your-key");
        return ldClient;
    }

    @Test
    void step3BridgesTheClientToFlagZen() {
        td.update(td.flag("howto-ld-checkout-flow").valueForAll(LDValue.of("EXPRESS")));

        FlagProvider provider = LaunchDarklyFlagProvider.create(ldClient);
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class);

        assertThat(flow.execute()).isEqualTo("express");
    }

    @Test
    void step4MapsTheContextToLaunchDarklyTargeting() {
        td.update(td.flag("checkout-flow")
                .variations(LDValue.of("PREMIUM"), LDValue.of("STANDARD"))
                .fallthroughVariation(1)
                .offVariation(1)
                .ifMatch("plan", LDValue.of("enterprise")).thenReturn(0));
        FlagProvider provider = LaunchDarklyFlagProvider.create(ldClient);

        EvaluationContext context = EvaluationContext.builder()
            .targetingKey("user-7291")
            .attribute("plan", "enterprise")
            .attribute("age", 32)
            .build();

        Optional<String> value = provider.getString("checkout-flow", context);

        assertThat(value).contains("PREMIUM");
        assertThat(provider.getString("checkout-flow")).contains("STANDARD");
    }

    @Test
    void step5TypedResolution() {
        td.update(td.flag("dark-mode").valueForAll(LDValue.of(true)));
        td.update(td.flag("max-retries").valueForAll(LDValue.of(5)));
        td.update(td.flag("sampling-ratio").valueForAll(LDValue.of(0.25)));
        td.update(td.flag("rate-limit").valueForAll(LDValue.of(5_000_000_000L)));
        FlagProvider provider = LaunchDarklyFlagProvider.create(ldClient);

        Optional<Boolean> enabled = provider.getBoolean("dark-mode");
        OptionalInt retries = provider.getInt("max-retries");
        OptionalDouble ratio = provider.getDouble("sampling-ratio");
        OptionalLong limit = provider.getLong("rate-limit");

        assertThat(enabled).contains(true);
        assertThat(retries).hasValue(5);
        assertThat(ratio).hasValue(0.25);
        assertThat(limit).hasValue(5_000_000_000L);
        assertThat(provider.getInt("rate-limit")).isEmpty();
    }

    @Test
    void absenceDetectionErrorForAFlagThatIsNotFound() {
        FlagProvider provider = LaunchDarklyFlagProvider.create(ldClient);

        assertThat(provider.getString("no-such-flag")).isEmpty();
    }

    @Test
    void absenceDetectionOffReturnsTheConfiguredOffVariation() {
        FlagProvider provider = LaunchDarklyFlagProvider.create(ldClient);
        td.update(td.flag("switched-off")
                .variations(LDValue.of("ON"), LDValue.of("OFF-VALUE"))
                .on(false)
                .offVariation(1));

        assertThat(provider.getString("switched-off")).contains("OFF-VALUE");
    }

    @Test
    void absenceDetectionFallthroughReturnsTheValue() {
        FlagProvider provider = LaunchDarklyFlagProvider.create(ldClient);
        td.update(td.flag("fallthrough").valueForAll(LDValue.of("X")));

        assertThat(provider.getString("fallthrough")).contains("X");
    }
}
