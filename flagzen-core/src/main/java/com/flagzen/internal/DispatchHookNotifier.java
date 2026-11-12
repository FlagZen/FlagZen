package com.flagzen.internal;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.HookFailureHandler;

import java.util.List;

/**
 * Core-internal composite that delivers dispatch events to registered hooks.
 * Generated proxies call {@link #dispatched} at their variant-resolution exit paths;
 * the event object is only allocated when at least one hook is registered.
 *
 * <p><strong>Failure isolation (ADR-027):</strong> each hook invocation is contained --
 * a throwing hook never breaks dispatch. {@link Throwable}s are caught per hook and
 * routed to the configured {@link HookFailureHandler}; only {@link VirtualMachineError}s
 * are rethrown (JVM integrity must never be swallowed). After a failure the remaining
 * hooks still receive the event, in registration order. A throwing failure handler is
 * swallowed outright -- no recursion, ever -- except for {@link VirtualMachineError}s,
 * which propagate from the handler just as they do from a hook.
 *
 * <p><strong>Re-entrancy:</strong> a dispatch made through this notifier while one of its
 * own hooks is being notified on the same thread -- a hook that resolves and calls a
 * feature of the same dispatcher -- is served normally but emits no event. Without the
 * guard such a hook would be notified of its own dispatch, recurse until the stack
 * overflowed, and the {@link StackOverflowError} would escape the user's original
 * dispatch. The guard is per notifier, so per dispatcher: a hook on one dispatcher that
 * calls a feature of another still notifies the other dispatcher's hooks. Recursion
 * across dispatchers still terminates, because each notifier is entered at most once per
 * thread. The guard is read only when hooks are registered, so the hook-free fast path
 * stays allocation-free.
 *
 * <p>Referenced by generated code through the 4-argument
 * {@code FeatureMetadata.createProxy} SPI; not part of the public API surface otherwise.
 */
public final class DispatchHookNotifier {

    /** Hook-free fast path: a shared no-op notifier with zero per-dispatch allocation. */
    public static final DispatchHookNotifier NOOP =
            new DispatchHookNotifier(List.of(), LoggingHookFailureHandler.INSTANCE);

    private final List<DispatchHook> hooks;
    private final HookFailureHandler failureHandler;

    /**
     * Per-thread flag set while THIS notifier's hooks are being notified. Per instance, not
     * static: each dispatcher owns one notifier, so a hook on dispatcher A that calls a
     * feature of dispatcher B still reaches B's hooks; only same-dispatcher recursion is
     * suppressed. A mutable one-element holder, so entering and leaving allocates nothing
     * after the thread's first notification.
     */
    private final ThreadLocal<boolean[]> notifying = ThreadLocal.withInitial(() -> new boolean[1]);

    private DispatchHookNotifier(List<DispatchHook> hooks, HookFailureHandler failureHandler) {
        this.hooks = List.copyOf(hooks);
        this.failureHandler = failureHandler;
    }

    /**
     * Creates a notifier with the default logging failure handler, or returns
     * {@link #NOOP} when the hook list is empty.
     * The hook list is copied: later mutation of the source list has no effect.
     *
     * @param hooks the hooks to notify, in registration order
     * @return a notifier delivering to the given hooks
     */
    public static DispatchHookNotifier of(List<DispatchHook> hooks) {
        return of(hooks, LoggingHookFailureHandler.INSTANCE);
    }

    /**
     * Creates a notifier routing hook failures to the given handler, or returns
     * {@link #NOOP} when the hook list is empty.
     * The hook list is copied: later mutation of the source list has no effect.
     *
     * @param hooks the hooks to notify, in registration order
     * @param failureHandler the sink hook failures are routed to
     * @return a notifier delivering to the given hooks
     */
    public static DispatchHookNotifier of(List<DispatchHook> hooks, HookFailureHandler failureHandler) {
        if (hooks.isEmpty()) {
            return NOOP;
        }
        return new DispatchHookNotifier(hooks, failureHandler);
    }

    /**
     * Returns whether at least one hook is registered on this notifier.
     * The dispatcher uses this to decide whether stale generated metadata
     * (ADR-025) is worth diagnosing: without hooks, missing events are harmless.
     *
     * @return true when at least one hook is registered
     */
    public boolean hasHooks() {
        return !hooks.isEmpty();
    }

    /**
     * Delivers one dispatch event to every registered hook, in registration order.
     * Hook failures are contained per hook and routed to the failure handler;
     * only {@link VirtualMachineError}s propagate to the caller.
     *
     * @param featureKey the verbatim feature flag key
     * @param outcome the dispatch outcome kind
     * @param variantValue the matched variant's canonical declared value, or its fully
     *        qualified class name when it declares none; {@code null} unless RESOLVED
     * @param rawFlagValue the raw provider value as a string, or {@code null}
     */
    public void dispatched(String featureKey, DispatchOutcome outcome, String variantValue, String rawFlagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        boolean[] active = notifying.get();
        if (active[0]) {
            // One of this notifier's hooks is dispatching on this thread: serve it, but never
            // notify about it.
            return;
        }
        active[0] = true;
        try {
            DispatchEvent event = new DispatchEvent(featureKey, outcome, variantValue, rawFlagValue);
            for (DispatchHook hook : hooks) {
                notifyContained(hook, event);
            }
        } finally {
            active[0] = false;
        }
    }

    /**
     * Delivers one dispatch event for an int-typed flag value. The value is stringified
     * only when hooks are registered, preserving the allocation-free hook-free fast path.
     * For {@link DispatchOutcome#RESOLVED} the stringified value is both the matched
     * variant value and the raw flag value: map-based typed dispatch looks the variant up
     * by the flag value itself, so on a hit its string form is the canonical declared key.
     * Ordered dispatch, whose branches match ranges, uses
     * {@link #resolved(String, String, int)} instead. For every other outcome the variant
     * value is {@code null}.
     *
     * @param featureKey the verbatim feature flag key
     * @param outcome the dispatch outcome kind
     * @param flagValue the provider-returned flag value
     */
    public void dispatched(String featureKey, DispatchOutcome outcome, int flagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        dispatchedTyped(featureKey, outcome, String.valueOf(flagValue));
    }

    /**
     * Delivers one dispatch event for a long-typed flag value.
     * Semantics identical to {@link #dispatched(String, DispatchOutcome, int)}.
     *
     * @param featureKey the verbatim feature flag key
     * @param outcome the dispatch outcome kind
     * @param flagValue the provider-returned flag value
     */
    public void dispatched(String featureKey, DispatchOutcome outcome, long flagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        dispatchedTyped(featureKey, outcome, String.valueOf(flagValue));
    }

    /**
     * Delivers one dispatch event for a double-typed flag value.
     * Semantics identical to {@link #dispatched(String, DispatchOutcome, int)}.
     *
     * @param featureKey the verbatim feature flag key
     * @param outcome the dispatch outcome kind
     * @param flagValue the provider-returned flag value
     */
    public void dispatched(String featureKey, DispatchOutcome outcome, double flagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        dispatchedTyped(featureKey, outcome, String.valueOf(flagValue));
    }

    /**
     * Delivers one dispatch event for a boolean-typed flag value.
     * Semantics identical to {@link #dispatched(String, DispatchOutcome, int)}.
     *
     * @param featureKey the verbatim feature flag key
     * @param outcome the dispatch outcome kind
     * @param flagValue the provider-returned flag value
     */
    public void dispatched(String featureKey, DispatchOutcome outcome, boolean flagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        dispatchedTyped(featureKey, outcome, String.valueOf(flagValue));
    }

    /**
     * Delivers one {@link DispatchOutcome#RESOLVED} event for an int-typed flag matched
     * by ordered dispatch. The variant value is the generated compile-time constant
     * naming the matched variant; the raw value is stringified only when hooks are
     * registered, preserving the allocation-free hook-free fast path.
     *
     * @param featureKey the verbatim feature flag key
     * @param variantValue the matched variant's canonical declared value, or its fully
     *        qualified class name when it declares none
     * @param rawFlagValue the provider-returned flag value
     */
    public void resolved(String featureKey, String variantValue, int rawFlagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        dispatched(featureKey, DispatchOutcome.RESOLVED, variantValue, String.valueOf(rawFlagValue));
    }

    /**
     * Delivers one RESOLVED event for a long-typed flag matched by ordered dispatch.
     * Semantics identical to {@link #resolved(String, String, int)}.
     *
     * @param featureKey the verbatim feature flag key
     * @param variantValue the matched variant's value, as for the int overload
     * @param rawFlagValue the provider-returned flag value
     */
    public void resolved(String featureKey, String variantValue, long rawFlagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        dispatched(featureKey, DispatchOutcome.RESOLVED, variantValue, String.valueOf(rawFlagValue));
    }

    /**
     * Delivers one RESOLVED event for a double-typed flag matched by ordered dispatch.
     * Semantics identical to {@link #resolved(String, String, int)}.
     *
     * @param featureKey the verbatim feature flag key
     * @param variantValue the matched variant's value, as for the int overload
     * @param rawFlagValue the provider-returned flag value
     */
    public void resolved(String featureKey, String variantValue, double rawFlagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        dispatched(featureKey, DispatchOutcome.RESOLVED, variantValue, String.valueOf(rawFlagValue));
    }

    /**
     * Delivers one RESOLVED event for a boolean-typed flag matched by ordered dispatch.
     * Semantics identical to {@link #resolved(String, String, int)}.
     *
     * @param featureKey the verbatim feature flag key
     * @param variantValue the matched variant's value, as for the int overload
     * @param rawFlagValue the provider-returned flag value
     */
    public void resolved(String featureKey, String variantValue, boolean rawFlagValue) {
        if (hooks.isEmpty()) {
            return;
        }
        dispatched(featureKey, DispatchOutcome.RESOLVED, variantValue, String.valueOf(rawFlagValue));
    }

    private void dispatchedTyped(String featureKey, DispatchOutcome outcome, String flagValueText) {
        String variantValue = (outcome == DispatchOutcome.RESOLVED) ? flagValueText : null;
        dispatched(featureKey, outcome, variantValue, flagValueText);
    }

    private void notifyContained(DispatchHook hook, DispatchEvent event) {
        try {
            hook.onDispatch(event);
        } catch (VirtualMachineError jvmFailure) {
            throw jvmFailure;
        } catch (Throwable failure) {
            reportContained(hook, event, failure);
        }
    }

    private void reportContained(DispatchHook hook, DispatchEvent event, Throwable failure) {
        try {
            failureHandler.onHookFailure(hook, event, failure);
        } catch (VirtualMachineError jvmFailure) {
            throw jvmFailure;
        } catch (Throwable handlerFailure) {
            // ADR-027: any other handler failure is swallowed outright -- no recursion, ever.
        }
    }
}
