package com.flagzen;

import com.flagzen.FlagZen.FlagZenConfiguration;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.DispatchHook;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Unit tests for hook registration on the FlagZen configuration:
 * null-hostility at configuration time and registration-order preservation.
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
}
