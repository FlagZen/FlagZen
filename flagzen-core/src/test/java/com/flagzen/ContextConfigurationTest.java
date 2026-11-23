package com.flagzen;

import com.flagzen.FlagZen.FlagZenConfiguration;
import com.flagzen.acceptance.fixtures.CheckoutFlow;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.ContextAccessor;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Unit tests for context accessor and default context registration on the FlagZen
 * configuration: null-hostility at configuration time, registration order, chaining,
 * and that both reach the built dispatcher.
 */
class ContextConfigurationTest {

    @Test
    void nullContextAccessorIsRejectedAtConfigurationTime() {
        Throwable failure = catchThrowable(
                () -> FlagZen.dispatcher(c -> c.provider(new InMemoryFlagProvider()).contextAccessor(null)));

        assertThat(failure)
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("contextAccessor");
    }

    @Test
    void nullDefaultContextIsRejectedAtConfigurationTime() {
        Throwable failure = catchThrowable(
                () -> FlagZen.dispatcher(c -> c.provider(new InMemoryFlagProvider()).defaultContext(null)));

        assertThat(failure)
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("defaultContext");
    }

    @Test
    void contextAccessorsArePreservedInRegistrationOrder() {
        ContextAccessor first = accessor("first", 0);
        ContextAccessor second = accessor("second", 0);
        FlagZenConfiguration config = new FlagZenConfiguration();

        config.contextAccessor(first).contextAccessor(second);

        assertThat(config.contextAccessors()).containsExactly(first, second);
    }

    @Test
    void contextAccessorRegistrationReturnsTheConfigurationForChaining() {
        FlagZenConfiguration config = new FlagZenConfiguration();

        assertThat(config.contextAccessor(accessor("a", 0))).isSameAs(config);
    }

    @Test
    void defaultContextRegistrationReturnsTheConfigurationForChaining() {
        FlagZenConfiguration config = new FlagZenConfiguration();

        assertThat(config.defaultContext(ctx("d"))).isSameAs(config);
    }

    @Test
    void theLastDefaultContextWins() {
        EvaluationContext second = ctx("second");
        FlagZenConfiguration config = new FlagZenConfiguration();

        config.defaultContext(ctx("first")).defaultContext(second);

        assertThat(config.defaultContext()).isSameAs(second);
    }

    @Test
    void withoutContextConfigurationThereAreNoAccessorsAndNoDefault() {
        FlagZenConfiguration config = new FlagZenConfiguration();

        assertThat(config.contextAccessors()).isEmpty();
        assertThat(config.defaultContext()).isNull();
    }

    @Test
    void theBuiltDispatcherConsultsTheAccessorsByPriorityBeforeTheDefault() {
        List<String> seen = new ArrayList<>();
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(recording(seen))
                .defaultContext(ctx("default-user"))
                .contextAccessor(accessor("low-priority", 10))
                .contextAccessor(accessor("high-priority", 1)));

        dispatcher.resolve(CheckoutFlow.class).execute();

        assertThat(seen).containsExactly("high-priority");
    }

    @Test
    void theBuiltDispatcherFallsBackToTheDefaultContext() {
        List<String> seen = new ArrayList<>();
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(recording(seen))
                .defaultContext(ctx("default-user"))
                .contextAccessor(accessor(null, 0)));

        dispatcher.resolve(CheckoutFlow.class).execute();

        assertThat(seen).containsExactly("default-user");
    }

    private static EvaluationContext ctx(String targetingKey) {
        return EvaluationContext.builder().targetingKey(targetingKey).build();
    }

    private static ContextAccessor accessor(String targetingKey, int priority) {
        return new ContextAccessor() {
            @Override
            public Optional<EvaluationContext> getContext() {
                return Optional.ofNullable(targetingKey).map(ContextConfigurationTest::ctx);
            }

            @Override
            public int priority() {
                return priority;
            }
        };
    }

    private static FlagProvider recording(List<String> seen) {
        return new FlagProvider() {
            @Override
            public Optional<String> getString(String key) {
                seen.add("<none>");
                return Optional.of("CLASSIC");
            }

            @Override
            public Optional<String> getString(String key, EvaluationContext context) {
                seen.add(context.targetingKey());
                return Optional.of("CLASSIC");
            }
        };
    }
}
