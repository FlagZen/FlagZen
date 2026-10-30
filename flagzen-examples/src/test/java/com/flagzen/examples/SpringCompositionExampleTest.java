package com.flagzen.examples;

import com.flagzen.FeatureDispatcher;
import com.flagzen.examples.composition.Checkout;
import com.flagzen.examples.composition.Features;
import com.flagzen.examples.composition.Greeting;
import com.flagzen.spi.FlagProvider;
import com.flagzen.spring.FlagZenAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/** A variant of one feature that uses another feature (Spring Boot). */
class SpringCompositionExampleTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FlagZenAutoConfiguration.class))
            .withUserConfiguration(FlagZenConfig.class);

    @Configuration
    static class FlagZenConfig {

        @Bean
        FlagProvider flagProvider() {
            Map<String, String> flags = Map.of("checkout", "EXPRESS", "payment-gateway", "WALLET");
            return key -> Optional.ofNullable(flags.get(key));
        }

        /** Hands the Spring-managed dispatcher to the variants that need it. */
        @Bean
        SmartInitializingSingleton installFeatures(FeatureDispatcher featureDispatcher) {
            return () -> Features.use(featureDispatcher);
        }
    }

    @Test
    void variantUsesAnotherFeatureThroughTheSpringDispatcher() {
        contextRunner.run(context -> {
            Checkout checkout = context.getBean(Checkout.class);

            assertThat(checkout.pay(100)).isEqualTo("express: wallet charged 100");
        });
    }

    @Test
    void variantsAreNotSpringBeansSoAutowiredFieldsStayEmpty() {
        contextRunner.run(context -> {
            Greeting greeting = context.getBean(Greeting.class);

            assertThat(greeting.greet()).isEqualTo("not injected");
        });
    }
}
