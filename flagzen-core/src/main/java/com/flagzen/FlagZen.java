package com.flagzen;

import com.flagzen.internal.DefaultFeatureDispatcher;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.FlagProvider;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;

/**
 * Entry point for FlagZen. Creates and configures a {@link FeatureDispatcher}.
 */
public final class FlagZen {

    private FlagZen() {
        // factory class
    }

    /**
     * Creates a dispatcher with the given configuration.
     *
     * @param configurer consumer that configures the dispatcher
     * @return a configured {@link FeatureDispatcher}
     */
    public static FeatureDispatcher dispatcher(Consumer<FlagZenConfiguration> configurer) {
        FlagZenConfiguration config = new FlagZenConfiguration();
        configurer.accept(config);
        return new DefaultFeatureDispatcher(config.flagProvider(), config.hooks());
    }

    /**
     * Configuration for FlagZen.
     */
    public static final class FlagZenConfiguration {
        private FlagProvider flagProvider;
        private final List<DispatchHook> hooks = new ArrayList<>();

        FlagZenConfiguration() {
        }

        /**
         * Sets the flag provider.
         *
         * @param flagProvider the provider to use
         * @return this configuration for chaining
         */
        public FlagZenConfiguration provider(FlagProvider flagProvider) {
            this.flagProvider = Objects.requireNonNull(flagProvider);
            return this;
        }

        /**
         * Registers a dispatch hook. Hooks are notified of every dispatch in
         * registration order; the hook set is immutable once the dispatcher is built.
         *
         * @param hook the hook to register; must not be null
         * @return this configuration for chaining
         * @throws NullPointerException if the hook is null (fail-fast at configuration time)
         */
        public FlagZenConfiguration hook(DispatchHook hook) {
            hooks.add(Objects.requireNonNull(hook, "hook must not be null"));
            return this;
        }

        FlagProvider flagProvider() {
            if (flagProvider == null) {
                throw new FlagZenException("No FlagProvider configured. Call provider() on FlagZenConfiguration.");
            }
            return flagProvider;
        }

        List<DispatchHook> hooks() {
            return hooks;
        }
    }
}
