package com.flagzen.internal;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.HookFailureHandler;

/**
 * Default {@link HookFailureHandler}: logs the failing hook's class and the thrown
 * exception at WARNING through JDK {@link System.Logger} (logger name
 * {@code "com.flagzen.hooks"}), which bridges to SLF4J/Log4j/JUL via standard
 * providers with zero external dependencies.
 *
 * <p>Every failure is logged -- no deduplication or rate limiting; operators needing
 * either plug their own handler. Core-internal; not part of the public API surface.
 */
public final class LoggingHookFailureHandler implements HookFailureHandler {

    /** The shared default handler instance. */
    public static final LoggingHookFailureHandler INSTANCE = new LoggingHookFailureHandler();

    private static final System.Logger LOGGER = System.getLogger("com.flagzen.hooks");

    private LoggingHookFailureHandler() {
        // singleton
    }

    @Override
    public void onHookFailure(DispatchHook hook, DispatchEvent event, Throwable failure) {
        LOGGER.log(System.Logger.Level.WARNING,
                () -> "flagzen hook failure: " + hook.getClass().getName()
                        + " threw " + failure.getClass().getSimpleName()
                        + " observing dispatch of '" + event.featureKey() + "'",
                failure);
    }
}
