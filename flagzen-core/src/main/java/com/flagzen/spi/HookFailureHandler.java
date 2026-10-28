package com.flagzen.spi;

/**
 * Receives failures thrown by {@link DispatchHook}s, outside the dispatch call path.
 *
 * <p>When a registered hook throws, dispatch completes unaffected: the failure is
 * contained and routed here instead of propagating to the dispatch caller
 * (only {@link VirtualMachineError}s propagate, preserving JVM integrity). Register
 * a custom handler through
 * {@code FlagZen.dispatcher(c -> c.provider(p).hook(h).hookFailureHandler(f))};
 * the default handler logs the hook class and exception at WARNING through
 * {@code System.Logger} ({@code "com.flagzen.hooks"}).
 *
 * <p>A throwing failure handler is swallowed outright -- no recursion, ever. The one
 * exception is a {@link VirtualMachineError}, which propagates to the dispatch caller.
 *
 * <p>Invoked synchronously on the dispatching thread, once per hook failure.
 */
@FunctionalInterface
public interface HookFailureHandler {

    /**
     * Called when a registered hook threw while observing a dispatch event.
     *
     * @param hook the hook that failed, for operator-facing identification
     * @param event the dispatch event the hook was observing when it failed
     * @param failure the {@link Throwable} the hook threw
     */
    void onHookFailure(DispatchHook hook, DispatchEvent event, Throwable failure);
}
