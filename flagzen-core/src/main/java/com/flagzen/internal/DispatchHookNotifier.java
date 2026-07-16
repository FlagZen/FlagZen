package com.flagzen.internal;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;

import java.util.List;

/**
 * Core-internal composite that delivers dispatch events to registered hooks.
 * Generated proxies call {@link #dispatched} at their variant-resolution exit paths;
 * the event object is only allocated when at least one hook is registered.
 *
 * <p>Referenced by generated code through the 4-argument
 * {@code FeatureMetadata.createProxy} SPI; not part of the public API surface otherwise.
 */
public final class DispatchHookNotifier {

    /** Hook-free fast path: a shared no-op notifier with zero per-dispatch allocation. */
    public static final DispatchHookNotifier NOOP = new DispatchHookNotifier(List.of());

    private final List<DispatchHook> hooks;

    private DispatchHookNotifier(List<DispatchHook> hooks) {
        this.hooks = List.copyOf(hooks);
    }

    /**
     * Creates a notifier for the given hooks, or returns {@link #NOOP} when empty.
     * The hook list is copied: later mutation of the source list has no effect.
     *
     * @param hooks the hooks to notify, in registration order
     * @return a notifier delivering to the given hooks
     */
    public static DispatchHookNotifier of(List<DispatchHook> hooks) {
        if (hooks.isEmpty()) {
            return NOOP;
        }
        return new DispatchHookNotifier(hooks);
    }

    /**
     * Delivers one dispatch event to every registered hook, in registration order.
     *
     * @param featureKey the verbatim feature flag key
     * @param outcome the dispatch outcome kind
     * @param variantValue the matched variant value; {@code null} unless RESOLVED
     * @param rawFlagValue the raw provider value as a string, or {@code null}
     */
    public void dispatched(String featureKey, DispatchOutcome outcome, String variantValue, String rawFlagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        DispatchEvent event = new DispatchEvent(featureKey, outcome, variantValue, rawFlagValue);
        for (DispatchHook hook : hooks) {
            hook.onDispatch(event);
        }
    }
}
