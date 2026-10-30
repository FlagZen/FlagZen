package com.flagzen;

import java.util.function.Supplier;

/**
 * The single seam between {@link FlagContext} and the mechanism that carries the
 * evaluation context on the current thread.
 *
 * <p>Only {@link FlagContext} uses it, and only {@link ContextCarriers#select()} names an
 * implementation, so swapping the carrier (for example a {@code ScopedValue} carrier on
 * JDK 25+ in a multi-release JAR) replaces that one selector class plus the new carrier.
 * {@link #set} and {@link #clear} exist for the unscoped {@link FlagContext} methods; a
 * carrier that only supports scoped binding cannot implement them faithfully.
 */
interface ContextCarrier {

    /**
     * Returns the context carried on the current thread, or {@code null}.
     *
     * @return the current context, or {@code null}
     */
    EvaluationContext current();

    /**
     * Carries {@code context} on the current thread until changed or cleared.
     *
     * @param context the context to carry
     */
    void set(EvaluationContext context);

    /**
     * Removes the context carried on the current thread.
     */
    void clear();

    /**
     * Runs {@code block} with {@code context} carried, then restores the previous state.
     *
     * @param context the non-null context to carry for the block
     * @param block the code to run
     * @param <T> the result type
     * @return the block's result
     */
    <T> T call(EvaluationContext context, Supplier<T> block);
}
