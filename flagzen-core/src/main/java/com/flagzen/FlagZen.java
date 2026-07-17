package com.flagzen;

import com.flagzen.internal.DefaultFeatureDispatcher;
import com.flagzen.internal.LoggingHookFailureHandler;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.FlagProvider;
import com.flagzen.spi.HookFailureHandler;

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
        return new DefaultFeatureDispatcher(config.flagProvider(), config.hooks(), config.hookFailureHandler());
    }

    /**
     * Configuration for FlagZen.
     */
    public static final class FlagZenConfiguration {
        private FlagProvider flagProvider;
        private final List<DispatchHook> hooks = new ArrayList<>();
        private HookFailureHandler hookFailureHandler;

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

        /**
         * Sets the handler that receives hook failures, replacing the default.
         *
         * <p>When a registered hook throws, dispatch completes unaffected and the
         * failure is routed to this handler with the hook's identity, the event, and
         * the thrown exception. The default handler logs the hook class and exception
         * at WARNING through {@code System.Logger} ({@code "com.flagzen.hooks"}).
         *
         * @param handler the failure handler; must not be null
         * @return this configuration for chaining
         * @throws NullPointerException if the handler is null (fail-fast at configuration time)
         */
        public FlagZenConfiguration hookFailureHandler(HookFailureHandler handler) {
            this.hookFailureHandler = Objects.requireNonNull(handler, "hookFailureHandler must not be null");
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

        HookFailureHandler hookFailureHandler() {
            if (hookFailureHandler == null) {
                return LoggingHookFailureHandler.INSTANCE;
            }
            return hookFailureHandler;
        }
    }
}
