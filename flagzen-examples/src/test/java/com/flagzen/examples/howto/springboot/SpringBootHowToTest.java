package com.flagzen.examples.howto.springboot;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.env.EnvironmentVariableFlagProvider;
import com.flagzen.FlagZenException;
import com.flagzen.hooks.UsageStatisticsCollector;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.FlagProvider;
import com.flagzen.spi.HookFailureHandler;
import com.flagzen.spring.FlagZenAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Backs the samples of docs/site/how-to/spring-boot.md and the Spring part of hooks.md. */
class SpringBootHowToTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FlagZenAutoConfiguration.class));

    @Service
    static class OrderService {
        @Autowired
        private CheckoutFlow checkoutFlow;

        public String process() {
            return checkoutFlow.execute();
        }
    }

    @Configuration
    static class StreamlinedFlags {
        @Bean
        FlagProvider flagProvider() {
            return key -> Optional.of("STREAMLINED");
        }
    }

    @Test
    void step3FeatureProxiesAreInjectedAndShareTheDispatcher() {
        runner.withUserConfiguration(StreamlinedFlags.class, OrderService.class).run(context ->
                assertThat(context.getBean(OrderService.class).process()).isEqualTo("streamlined"));
    }

    @Test
    void step3FeatureProxiesShareOneDispatcher() {
        runner.withUserConfiguration(StreamlinedFlags.class, OrderService.class).run(context ->
                assertThat(context.getBeansOfType(FeatureDispatcher.class)).hasSize(1));
    }

    @Test
    void step4WithoutAFlagProviderBeanEveryFlagIsEmpty() {
        runner.withUserConfiguration(OrderService.class).run(context ->
                assertThatThrownBy(() -> context.getBean(OrderService.class).process())
                        .isInstanceOf(FlagZenException.class));
    }

    @Configuration
    static class EnvFlagsConfig {
        @Bean
        public FlagProvider flagProvider() {
            return new EnvironmentVariableFlagProvider();
        }
    }

    @Test
    void step4ACustomFlagProviderBeanIsUsed() {
        runner.withUserConfiguration(EnvFlagsConfig.class).run(context ->
                assertThat(context.getBean(FlagProvider.class)).isInstanceOf(EnvironmentVariableFlagProvider.class));
    }

    @Configuration
    @Profile("production")
    static class ProdFlagsConfig {
        @Bean
        public FlagProvider flagProvider() {
            return new EnvironmentVariableFlagProvider();
        }
    }

    @Configuration
    @Profile("test")
    static class TestFlagsConfig {
        @Bean
        public FlagProvider flagProvider() {
            Map<String, String> flags = Map.of("howto-spring-checkout-flow", "STREAMLINED");
            return key -> Optional.ofNullable(flags.get(key));
        }
    }

    @Test
    void step5TestProfileSelectsTheTestProvider() {
        runner.withUserConfiguration(ProdFlagsConfig.class, TestFlagsConfig.class, OrderService.class)
                .withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles("test"))
                .run(context -> assertThat(context.getBean(OrderService.class).process()).isEqualTo("streamlined"));
    }

    @Test
    void step5ProductionProfileSelectsTheEnvironmentProvider() {
        runner.withUserConfiguration(ProdFlagsConfig.class, TestFlagsConfig.class)
                .withInitializer(ctx -> ctx.getEnvironment().setActiveProfiles("production"))
                .run(context -> assertThat(context.getBean(FlagProvider.class))
                        .isInstanceOf(EnvironmentVariableFlagProvider.class));
    }

    static final List<String> HOOK_LOG = new ArrayList<>();

    @Configuration
    static class OverrideDispatcherConfig {
        @Bean
        public FlagProvider flagProvider() {
            return key -> Optional.of("STREAMLINED");
        }

        @Bean
        public FeatureDispatcher featureDispatcher(FlagProvider provider) {
            return FlagZen.dispatcher(c -> c.provider(provider));
        }

        @Bean
        DispatchHook ignoredHook() {
            return event -> HOOK_LOG.add("ignored " + event.featureKey());
        }
    }

    @Test
    void step6CustomDispatcherBeanMakesTheAutoConfigurationBackOffAndRegisterNoHooks() {
        HOOK_LOG.clear();
        runner.withUserConfiguration(OverrideDispatcherConfig.class, OrderService.class).run(context -> {
            assertThat(context.getBean(OrderService.class).process()).isEqualTo("streamlined");
            assertThat(HOOK_LOG).isEmpty();
        });
    }

    static final List<String> ORDER_LOG = new ArrayList<>();

    @Configuration
    static class HookConfig {
        @Bean
        public FlagProvider flagProvider() {
            return key -> Optional.of("STREAMLINED");
        }

        @Bean
        @Order(2)
        DispatchHook secondHook() {
            return event -> ORDER_LOG.add("second " + event.variantValue());
        }

        @Bean
        @Order(1)
        DispatchHook loggingHook() {
            return event -> ORDER_LOG.add("first " + event.featureKey() + " -> " + event.variantValue());
        }

        @Bean
        @Order(3)
        UsageStatisticsCollector usageStatistics() {
            return new UsageStatisticsCollector();
        }
    }

    @Test
    void step7HookBeansAreRegisteredInSpringOrder() {
        ORDER_LOG.clear();
        runner.withUserConfiguration(HookConfig.class, OrderService.class).run(context -> {
            context.getBean(OrderService.class).process();

            assertThat(ORDER_LOG).containsExactly(
                    "first howto-spring-checkout-flow -> STREAMLINED", "second STREAMLINED");
            assertThat(context.getBean(UsageStatisticsCollector.class).snapshot().features())
                    .containsKey("howto-spring-checkout-flow");
        });
    }

    static final List<String> FAILURES = new ArrayList<>();

    @Configuration
    static class FailureHandlerConfig {
        @Bean
        public FlagProvider flagProvider() {
            return key -> Optional.of("STREAMLINED");
        }

        @Bean
        DispatchHook brokenHook() {
            return event -> {
                throw new IllegalStateException("boom");
            };
        }

        @Bean
        HookFailureHandler failureHandler() {
            return (hook, event, failure) -> FAILURES.add(failure.getMessage());
        }
    }

    @Test
    void hooksPageHookFailureHandlerBeanReplacesTheDefault() {
        FAILURES.clear();
        runner.withUserConfiguration(FailureHandlerConfig.class, OrderService.class).run(context -> {
            assertThat(context.getBean(OrderService.class).process()).isEqualTo("streamlined");
            assertThat(FAILURES).containsExactly("boom");
        });
    }

    @Test
    void unmatchedValueSurfacesAsUnmatchedVariantException() {
        runner.withUserConfiguration(OrderService.class)
                .withBean(FlagProvider.class, () -> key -> Optional.of("NOPE"))
                .run(context -> assertThatThrownBy(() -> context.getBean(OrderService.class).process())
                        .isInstanceOf(UnmatchedVariantException.class));
    }
}
