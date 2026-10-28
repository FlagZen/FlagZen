package com.flagzen;

import com.flagzen.FlagZen.FlagZenConfiguration;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.internal.LoggingHookFailureHandler;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.HookFailureHandler;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Unit tests for hook and hook-failure-handler registration on the FlagZen
 * configuration: null-hostility at configuration time, registration-order
 * preservation, and the default failure handler.
 */
class HookRegistrationTest {

    @Test
    void nullHookIsRejectedAtConfigurationTime() {
        Throwable failure = catchThrowable(
                () -> FlagZen.dispatcher(c -> c.provider(new InMemoryFlagProvider()).hook(null)));

        assertThat(failure)
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("hook");
    }

    @Test
    void hooksArePreservedInRegistrationOrder() {
        DispatchHook first = event -> { };
        DispatchHook second = event -> { };
        FlagZenConfiguration config = new FlagZenConfiguration();

        config.hook(first).hook(second);

        assertThat(config.hooks()).containsExactly(first, second);
    }

    @Test
    void hookRegistrationReturnsTheConfigurationForChaining() {
        FlagZenConfiguration config = new FlagZenConfiguration();

        assertThat(config.hook(event -> { })).isSameAs(config);
    }

    @Test
    void nullFailureHandlerIsRejectedAtConfigurationTime() {
        Throwable failure = catchThrowable(
                () -> FlagZen.dispatcher(c -> c.provider(new InMemoryFlagProvider()).hookFailureHandler(null)));

        assertThat(failure)
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("hookFailureHandler");
    }

    @Test
    void failureHandlerRegistrationReturnsTheConfigurationForChaining() {
        FlagZenConfiguration config = new FlagZenConfiguration();

        assertThat(config.hookFailureHandler((hook, event, failure) -> { })).isSameAs(config);
    }

    @Test
    void configuredFailureHandlerReplacesTheDefault() {
        HookFailureHandler customHandler = (hook, event, failure) -> { };
        FlagZenConfiguration config = new FlagZenConfiguration();

        config.hookFailureHandler(customHandler);

        assertThat(config.hookFailureHandler()).isSameAs(customHandler);
    }

    @Test
    void defaultFailureHandlerIsTheLoggingHandler() {
        FlagZenConfiguration config = new FlagZenConfiguration();

        assertThat(config.hookFailureHandler()).isSameAs(LoggingHookFailureHandler.INSTANCE);
    }
}
