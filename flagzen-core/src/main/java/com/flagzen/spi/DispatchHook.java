package com.flagzen.spi;

/**
 * Observes flag dispatches. Register through
 * {@code FlagZen.dispatcher(c -> c.provider(p).hook(h))}; every dispatch then delivers
 * one {@link DispatchEvent} to each registered hook, in registration order.
 *
 * <p>Hooks observe -- they never influence variant resolution. Delivery is synchronous
 * on the dispatch path.
 *
 * <p>Implementations must tolerate {@link DispatchOutcome} kinds unknown at their
 * compile time; the outcome taxonomy may grow in minor releases.
 *
 * @see HookFailureHandler
 */
@FunctionalInterface
public interface DispatchHook {

    /**
     * Called once per dispatch with the event describing it.
     *
     * @param event the dispatch event
     */
    void onDispatch(DispatchEvent event);
}
