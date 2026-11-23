package com.flagzen.examples.howto.environment;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.env.EnvironmentVariableFlagProvider;
import com.flagzen.keymapping.ConflictStrategy;
import com.flagzen.keymapping.FlagKeyFormats;
import com.flagzen.keymapping.FlagKeyParsers;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Backs the samples of docs/site/how-to/environment-variables.md. */
class EnvironmentHowToTest {

    @Test
    void step2And3DefaultProviderMapsFlagzenPrefixedVariablesToKebabCaseKeys() {
        FlagProvider provider = EnvironmentVariableFlagProvider.builder()
                .environmentSource(() -> Map.of(
                        "FLAGZEN_HOWTO_ENV_CHECKOUT_FLOW", "STREAMLINED",
                        "FLAGZEN_MAX_RETRIES", "10"))
                .build();
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        CheckoutFlow flow = dispatcher.resolve(CheckoutFlow.class);

        assertThat(flow.execute()).isEqualTo("streamlined");
    }

    private static FlagProvider providerWithMaxRetriesTen() {
        return EnvironmentVariableFlagProvider.builder()
                .environmentSource(() -> Map.of("FLAGZEN_MAX_RETRIES", "10"))
                .build();
    }

    @Test
    void step2And3DefaultProviderServesTheStringForm() {
        FlagProvider provider = providerWithMaxRetriesTen();

        assertThat(provider.getString("max-retries")).contains("10");
    }

    @Test
    void step2And3DefaultProviderParsesTheIntForm() {
        FlagProvider provider = providerWithMaxRetriesTen();

        assertThat(provider.getInt("max-retries")).hasValue(10);
    }

    @Test
    void step2NoArgConstructorReadsTheRealEnvironment() {
        // Same defaults, real System.getenv(): nothing FLAGZEN_ is set here.
        assertThat(new EnvironmentVariableFlagProvider().getString("checkout-flow")).isEmpty();
    }

    @Test
    void step2CreateReadsTheRealEnvironment() {
        assertThat(EnvironmentVariableFlagProvider.create().getString("checkout-flow")).isEmpty();
    }

    @Test
    void step4CustomPrefix() {
        FlagProvider provider = EnvironmentVariableFlagProvider.builder()
            .environmentSource(() -> Map.of("MYAPP_CHECKOUT_FLOW", "STREAMLINED", "FLAGZEN_CHECKOUT_FLOW", "X"))
            .parser(FlagKeyParsers.screamingSnakeCase("MYAPP_"))
            .formatter(FlagKeyFormats.kebabCase())
            .build();

        assertThat(provider.getString("checkout-flow")).contains("STREAMLINED");
    }

    @Test
    void step5CustomParserAndFormatter() {
        FlagProvider provider = EnvironmentVariableFlagProvider.builder()
            .environmentSource(() -> Map.of("myAppCheckoutFlow", "STREAMLINED"))
            .parser(FlagKeyParsers.camelCase("myApp"))
            .formatter(FlagKeyFormats.dotCase())
            .build();

        assertThat(provider.getString("checkout.flow")).contains("STREAMLINED");
    }

    private static Map<String, String> conflictingEnvironment() {
        Map<String, String> env = new LinkedHashMap<>();
        env.put("FLAGZEN_CHECKOUT_FLOW", "A");
        env.put("MYAPP_CHECKOUT_FLOW", "B");
        return env;
    }

    @Test
    void step6ConflictsWarnByDefault() {
        Map<String, String> env = conflictingEnvironment();
        List<String> warnings = new ArrayList<>();

        EnvironmentVariableFlagProvider.builder()
            .environmentSource(() -> env)
            .parser(FlagKeyParsers.screamingSnakeCase("FLAGZEN_"))
            .parser(FlagKeyParsers.screamingSnakeCase("MYAPP_"))
            .warningConsumer(warnings::add)
            .build();

        assertThat(warnings).hasSize(1);
    }

    @Test
    void step6ConflictsFailWithError() {
        Map<String, String> env = conflictingEnvironment();
        List<String> warnings = new ArrayList<>();

        assertThatThrownBy(() -> EnvironmentVariableFlagProvider.builder()
            .environmentSource(() -> env)
            .parser(FlagKeyParsers.screamingSnakeCase("FLAGZEN_"))
            .parser(FlagKeyParsers.screamingSnakeCase("MYAPP_"))
            .onConflict(ConflictStrategy.ERROR)  // Throw on conflict
            .warningConsumer(warnings::add)
            .build())
            .isInstanceOf(IllegalStateException.class);
    }
}
