package com.flagzen.spi;

/**
 * Observes flag dispatches. Register through
 * {@code FlagZen.dispatcher(c -> c.provider(p).hook(h))}; every dispatch then delivers
 * one {@link DispatchEvent} to each registered hook, in registration order.
 *
 * <p>Hooks observe -- they never influence variant resolution. Delivery is synchronous
 * on the dispatch path.
 *
 * <p>A hook may itself resolve and call a feature. Such a dispatch, made on the same
 * thread while hooks are being notified, is served normally but emits no event to any
 * hook, so a hook is never notified of its own dispatches and can never recurse.
 *
 * <p>Aggregate on {@link DispatchEvent#featureKey()} and
 * {@link DispatchEvent#variantValue()}, which are bounded by the declared features and
 * variants; never on {@link DispatchEvent#rawFlagValue()}, which is unbounded.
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
