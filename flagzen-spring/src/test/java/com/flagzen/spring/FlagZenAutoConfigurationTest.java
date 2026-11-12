package com.flagzen.spring;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.spi.ContextAccessor;
import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.FlagProvider;
import com.flagzen.spi.HookFailureHandler;
import com.flagzen.spring.fixtures.CountingMetadata;
import com.flagzen.spring.fixtures.Greeting;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.core.annotation.Order;

import java.util.List;
import java.util.Optional;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for {@link FlagZenAutoConfiguration} with {@link ApplicationContextRunner}:
 * the dispatcher bean, its provider fallback, back-off, and hook wiring.
 */
class FlagZenAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(FlagZenAutoConfiguration.class));

    @Test
    void createsADispatcherFromTheFlagProviderBean() {
        runner.withUserConfiguration(HelloProviderConfig.class).run(context -> {
            assertThat(context).hasSingleBean(FeatureDispatcher.class);
            assertThat(context.getBean(Greeting.class).text()).isEqualTo("hello");
        });
    }

    @Test
    void fallsBackToAnEmptyProviderSoTheDefaultVariantAnswers() {
        runner.run(context -> assertThat(context.getBean(Greeting.class).text()).isEqualTo("silent"));
    }

    @Test
    void backsOffWhenTheUserDefinesADispatcher() {
        runner.withUserConfiguration(UserDispatcherConfig.class).run(context -> {
            assertThat(context).hasSingleBean(FeatureDispatcher.class);
            assertThat(context.getBean(FeatureDispatcher.class)).isSameAs(UserDispatcherConfig.DISPATCHER);
        });
    }

    @Test
    void registersHookBeansInOrderAndRoutesTheirFailuresToTheHandlerBean() {
        runner.withUserConfiguration(HelloProviderConfig.class, HooksConfig.class).run(context -> {
            context.getBean(Greeting.class).text();

            HooksConfig hooks = context.getBean(HooksConfig.class);
            assertThat(hooks.arrivals).containsExactly("first", "second");
            assertThat(hooks.failures).singleElement().isInstanceOf(IllegalStateException.class);
        });
    }

    @Test
    void buildsTheFeatureCatalogOncePerContextSoStartupReportsAreNotRepeated() {
        int before = CountingMetadata.instances();

        runner.withUserConfiguration(HelloProviderConfig.class).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(CountingMetadata.instances() - before).isEqualTo(1);
        });
    }

    @Test
    void contextAccessorBeansAreConsultedByPriorityBeforeTheDefaultContextBean() {
        runner.withUserConfiguration(RecordingProviderConfig.class, AccessorsConfig.class, DefaultContextConfig.class)
                .run(context -> {
                    context.getBean(Greeting.class).text();

                    assertThat(context.getBean(RecordingProviderConfig.class).seen).containsExactly("high-priority");
                });
    }

    @Test
    void aSingleEvaluationContextBeanBecomesTheDefaultContext() {
        runner.withUserConfiguration(RecordingProviderConfig.class, DefaultContextConfig.class).run(context -> {
            context.getBean(Greeting.class).text();

            assertThat(context.getBean(RecordingProviderConfig.class).seen).containsExactly("service-default");
        });
    }

    @Test
    void thePrimaryEvaluationContextBeanWinsAmongSeveral() {
        runner.withUserConfiguration(RecordingProviderConfig.class, DefaultContextConfig.class, PrimaryContextConfig.class)
                .run(context -> {
                    context.getBean(Greeting.class).text();

                    assertThat(context.getBean(RecordingProviderConfig.class).seen).containsExactly("primary-default");
                });
    }

    @Test
    void severalEvaluationContextBeansWithoutAPrimaryFailStartup() {
        runner.withUserConfiguration(RecordingProviderConfig.class, DefaultContextConfig.class, SecondContextConfig.class)
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .hasRootCauseInstanceOf(NoUniqueBeanDefinitionException.class)
                        .rootCause().hasMessageContaining("serviceDefault").hasMessageContaining("secondDefault"));
    }

    @Test
    void withoutContextBeansTheLookupStaysContextless() {
        runner.withUserConfiguration(RecordingProviderConfig.class).run(context -> {
            context.getBean(Greeting.class).text();

            assertThat(context.getBean(RecordingProviderConfig.class).seen).containsExactly("<none>");
        });
    }

    @Configuration(proxyBeanMethods = false)
    static class RecordingProviderConfig {
        final List<String> seen = new CopyOnWriteArrayList<>();

        @Bean
        FlagProvider flagProvider() {
            return new FlagProvider() {
                @Override
                public Optional<String> getString(String key) {
                    seen.add("<none>");
                    return Optional.of("HELLO");
                }

                @Override
                public Optional<String> getString(String key, EvaluationContext context) {
                    seen.add(context.targetingKey());
                    return Optional.of("HELLO");
                }
            };
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class AccessorsConfig {
        @Bean
        ContextAccessor lowPriorityAccessor() {
            return accessor("low-priority", 10);
        }

        @Bean
        ContextAccessor highPriorityAccessor() {
            return accessor("high-priority", 1);
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class DefaultContextConfig {
        @Bean
        EvaluationContext serviceDefault() {
            return ctx("service-default");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class PrimaryContextConfig {
        @Bean
        @Primary
        EvaluationContext primaryDefault() {
            return ctx("primary-default");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class SecondContextConfig {
        @Bean
        EvaluationContext secondDefault() {
            return ctx("second-default");
        }
    }

    private static EvaluationContext ctx(String targetingKey) {
        return EvaluationContext.builder().targetingKey(targetingKey).build();
    }

    private static ContextAccessor accessor(String targetingKey, int priority) {
        return new ContextAccessor() {
            @Override
            public Optional<EvaluationContext> getContext() {
                return Optional.of(ctx(targetingKey));
            }

            @Override
            public int priority() {
                return priority;
            }
        };
    }

    @Configuration(proxyBeanMethods = false)
    static class HelloProviderConfig {
        @Bean
        FlagProvider flagProvider() {
            return key -> Optional.of("HELLO");
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class UserDispatcherConfig {
        static final FeatureDispatcher DISPATCHER = new FeatureDispatcher() {
            @Override
            public <T> T resolve(Class<T> featureType) {
                throw new UnsupportedOperationException();
            }

            @Override
            public <T> T resolve(Class<T> featureType, EvaluationContext context) {
                throw new UnsupportedOperationException();
            }
        };

        @Bean
        FeatureDispatcher featureDispatcher() {
            return DISPATCHER;
        }
    }

    @Configuration(proxyBeanMethods = false)
    static class HooksConfig {
        final List<String> arrivals = new CopyOnWriteArrayList<>();
        final List<Throwable> failures = new CopyOnWriteArrayList<>();

        @Bean
        @Order(2)
        DispatchHook secondHook() {
            return event -> {
                arrivals.add("second");
                throw new IllegalStateException("boom");
            };
        }

        @Bean
        @Order(1)
        DispatchHook firstHook() {
            return (DispatchEvent event) -> arrivals.add("first");
        }

        @Bean
        HookFailureHandler hookFailureHandler() {
            return (hook, event, failure) -> failures.add(failure);
        }
    }
}
