package com.flagzen.internal;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.ContextAccessor;
import com.flagzen.spi.FlagProvider;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * {@link FlagProvider} wrapper that applies ADR-011's ambient part of the context chain
 * at dispatch time, on the dispatching thread: accessor &gt; scoped &gt; default.
 *
 * <p>The proxy has already read the scoped context ({@code FlagContext.current()}) and
 * passes it to the contextful method, or calls the contextless method when there is
 * none. This wrapper consults the accessors first, then that scoped context, then the
 * default context. When none provides a context it makes the contextless lookup.
 *
 * <p>Accessor failures are programmer errors and surface from the feature call: an
 * exception an accessor throws propagates unchanged, and an accessor returning a null
 * {@code Optional} fails with a {@link NullPointerException} naming its class.
 *
 * <p>The dispatcher installs it only when accessors or a default context are configured,
 * so a plain dispatcher's hot path is unchanged. Each method calls the delegate's
 * same-typed method, never a {@link FlagProvider} default, so a provider's own override
 * is always honoured.
 */
final class ContextResolvingFlagProvider implements FlagProvider {

    private final FlagProvider delegate;
    private final List<ContextAccessor> accessors;
    private final EvaluationContext defaultContext;

    /**
     * @param delegate the provider that answers lookups
     * @param accessors the accessors in registration order; they are consulted by ascending
     *        {@link ContextAccessor#priority()}, equal priorities in registration order
     * @param defaultContext the last-resort context, or {@code null}
     */
    ContextResolvingFlagProvider(FlagProvider delegate, List<ContextAccessor> accessors,
                                 EvaluationContext defaultContext) {
        this.delegate = delegate;
        this.accessors = accessors.stream()
                .sorted(Comparator.comparingInt(ContextAccessor::priority))
                .toList();
        this.defaultContext = defaultContext;
    }

    private EvaluationContext contextFor(EvaluationContext scoped) {
        for (ContextAccessor accessor : accessors) {
            Optional<EvaluationContext> context = accessor.getContext();
            if (context == null) {
                throw nullOptional(accessor);
            }
            if (context.isPresent()) {
                return context.get();
            }
        }
        return scoped != null ? scoped : defaultContext;
    }

    /**
     * A null {@code Optional} is a programmer error in the accessor: fail fast and name the
     * accessor's class, rather than masking it with a lower-precedence context.
     */
    private static NullPointerException nullOptional(ContextAccessor accessor) {
        return new NullPointerException("ContextAccessor " + accessor.getClass().getName()
                + " returned null from getContext(); return Optional.empty() when no context is available");
    }

    @Override
    public Optional<String> getString(String key) {
        return getString(key, null);
    }

    @Override
    public Optional<String> getString(String key, EvaluationContext scoped) {
        EvaluationContext context = contextFor(scoped);
        return context == null ? delegate.getString(key) : delegate.getString(key, context);
    }

    @Override
    public Optional<Boolean> getBoolean(String key) {
        return getBoolean(key, null);
    }

    @Override
    public Optional<Boolean> getBoolean(String key, EvaluationContext scoped) {
        EvaluationContext context = contextFor(scoped);
        return context == null ? delegate.getBoolean(key) : delegate.getBoolean(key, context);
    }

    @Override
    public OptionalInt getInt(String key) {
        return getInt(key, null);
    }

    @Override
    public OptionalInt getInt(String key, EvaluationContext scoped) {
        EvaluationContext context = contextFor(scoped);
        return context == null ? delegate.getInt(key) : delegate.getInt(key, context);
    }

    @Override
    public OptionalLong getLong(String key) {
        return getLong(key, null);
    }

    @Override
    public OptionalLong getLong(String key, EvaluationContext scoped) {
        EvaluationContext context = contextFor(scoped);
        return context == null ? delegate.getLong(key) : delegate.getLong(key, context);
    }

    @Override
    public OptionalDouble getDouble(String key) {
        return getDouble(key, null);
    }

    @Override
    public OptionalDouble getDouble(String key, EvaluationContext scoped) {
        EvaluationContext context = contextFor(scoped);
        return context == null ? delegate.getDouble(key) : delegate.getDouble(key, context);
    }
}
