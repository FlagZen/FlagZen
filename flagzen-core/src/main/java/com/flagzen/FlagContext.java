package com.flagzen;

import java.util.function.Supplier;

/**
 * Block-scoped holder for the {@link EvaluationContext} of the current thread.
 *
 * <p>Generated proxies read {@link #current()} on every dispatch. Use
 * {@link #run(EvaluationContext, Runnable)} or {@link #run(EvaluationContext, Supplier)}
 * to scope a context to a block; it is restored when the block exits, even on an
 * exception.
 *
 * <p>{@link FeatureDispatcher} never writes this holder. An explicit context passed to
 * {@link FeatureDispatcher#resolve(Class, EvaluationContext)} is bound to the returned
 * proxy instead, and context accessors and the default context are consulted at
 * dispatch time on the dispatching thread.
 *
 * <p>The context lives only on the thread that set it: it does not follow work handed to
 * another thread or executor.
 */
public final class FlagContext {

    private static final ContextCarrier CARRIER = ContextCarriers.select();

    private FlagContext() {
        // utility class
    }

    /**
     * Returns the current evaluation context, or {@code null} if none is set.
     *
     * @return the current context
     */
    public static EvaluationContext current() {
        return CARRIER.current();
    }

    /**
     * Sets the current evaluation context on this thread until it is changed or cleared.
     * An unscoped context left on a pooled thread leaks into the next task that thread
     * runs.
     *
     * @param context the context to set
     * @deprecated since 2.0.0, for removal in 3.0.0. Use
     *     {@link #run(EvaluationContext, Runnable)} or {@link #run(EvaluationContext, Supplier)},
     *     which restore the previous context when the block exits. A scoped binding is the
     *     only form a {@code ScopedValue}-backed carrier on newer JDKs can support.
     */
    @Deprecated(since = "2.0.0", forRemoval = true)
    public static void set(EvaluationContext context) {
        CARRIER.set(context);
    }

    /**
     * Clears the current evaluation context on this thread.
     *
     * @deprecated since 2.0.0, for removal in 3.0.0, together with
     *     {@link #set(EvaluationContext)}. A context bound with
     *     {@link #run(EvaluationContext, Runnable)} needs no clearing.
     */
    @Deprecated(since = "2.0.0", forRemoval = true)
    public static void clear() {
        CARRIER.clear();
    }

    /**
     * Executes the given block with the specified evaluation context active.
     * The context is available via {@link #current()} for the duration of the block,
     * and is restored to the previous value (or cleared) when the block completes.
     *
     * @param context the evaluation context to activate
     * @param block the code to execute within the scoped context
     */
    public static void run(EvaluationContext context, Runnable block) {
        run(context, () -> {
            block.run();
            return null;
        });
    }

    /**
     * Executes the given block with the specified evaluation context active,
     * returning the block's result.
     * The context is available via {@link #current()} for the duration of the block,
     * and is restored to the previous value (or cleared) when the block completes.
     *
     * @param context the evaluation context to activate
     * @param block the code to execute within the scoped context
     * @param <T> the return type
     * @return the result of the block
     */
    public static <T> T run(EvaluationContext context, Supplier<T> block) {
        if (context == null) {
            throw new FlagZenException("EvaluationContext must not be null. To run without a context, call the block directly.");
        }
        return CARRIER.call(context, block);
    }
}
