package com.flagzen.spi;

import com.flagzen.EvaluationContext;

import java.util.Optional;

/**
 * SPI for providing evaluation context from ambient sources.
 * Implementations supply context from framework-specific sources
 * such as HTTP request attributes or security principals.
 *
 * <p>Multiple accessors can be registered on a dispatcher; they are consulted in priority order.
 * They are sorted by {@link #priority()} (lower value = higher priority; equal priorities
 * keep registration order), and the first non-empty result wins.
 *
 * <p>Context accessors are consulted on every proxy call, on the calling thread, so
 * {@link #getContext()} sees that thread's request state. They are not consulted for a
 * proxy bound to an explicit context by
 * {@link com.flagzen.FeatureDispatcher#resolve(Class, EvaluationContext)}.
 *
 * <p><strong>Failure policy.</strong> A misbehaving accessor is a programmer error, and
 * FlagZen surfaces it instead of silently falling back to a lower-precedence context:
 * <ul>
 *   <li>An exception thrown by {@link #getContext()} propagates unchanged out of the
 *       feature method call that consulted it. Lower-priority accessors, the scoped
 *       context and the default context are not consulted.</li>
 *   <li>Returning a {@code null} {@code Optional} fails the feature call with a
 *       {@link NullPointerException} whose message names the accessor's class.</li>
 * </ul>
 * An accessor that may legitimately run outside its source's scope (for example, off a
 * request thread) should detect that and return {@link Optional#empty()}.
 */
public interface ContextAccessor {

    /**
     * Returns the current evaluation context from this accessor's source,
     * or empty if no context is available. Never returns {@code null}.
     *
     * @return the evaluation context, or empty; never {@code null}
     */
    Optional<EvaluationContext> getContext();

    /**
     * Returns the priority of this accessor. Lower values indicate higher priority.
     * When multiple accessors return a context, the one with the lowest priority value wins.
     *
     * @return the priority value
     */
    int priority();
}
