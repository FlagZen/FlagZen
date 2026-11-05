package com.flagzen;

/**
 * Resolves a feature interface to its active variant proxy.
 * The proxy re-evaluates the flag on every method call (dynamic dispatch).
 *
 * <p>Evaluation context is chosen per call, on the calling thread, in this fixed order
 * (ADR-011): the context bound by {@link #resolve(Class, EvaluationContext)}, then the
 * first context returned by a registered {@link com.flagzen.spi.ContextAccessor}, then
 * the block-scoped {@link FlagContext}, then the configured default context. When none
 * applies, the provider gets a contextless lookup. Resolving never writes
 * {@link FlagContext}.
 */
public interface FeatureDispatcher {

    /**
     * Resolves the given feature type to a dispatch proxy.
     * The proxy delegates each method call to the variant matching
     * the current flag value from the configured provider. Accessors, the scoped
     * {@link FlagContext} and the default context are consulted on each call, on the
     * thread that makes the call, so one proxy can be shared across threads and requests.
     *
     * @param featureType the feature interface class
     * @param <T> the feature type
     * @return a proxy that dispatches to the active variant
     */
    <T> T resolve(Class<T> featureType);

    /**
     * Resolves the given feature type to a dispatch proxy bound to the provided evaluation
     * context. Every call on the returned proxy uses {@code context}, whatever the calling
     * thread carries; accessors, the scoped {@link FlagContext} and the default context are
     * not consulted. Each call returns a new proxy, so proxies bound to different contexts
     * coexist. A {@code null} context means "no bound context" and behaves exactly like
     * {@link #resolve(Class)}.
     *
     * <p>The binding covers this proxy's own flag only. A feature that the selected variant
     * calls internally does not see {@code context}; use {@link FlagContext#run} to target
     * both.
     *
     * @param featureType the feature interface class
     * @param context the evaluation context bound to the proxy, or {@code null}
     * @param <T> the feature type
     * @return a proxy that dispatches to the active variant using {@code context}
     */
    <T> T resolve(Class<T> featureType, EvaluationContext context);
}
