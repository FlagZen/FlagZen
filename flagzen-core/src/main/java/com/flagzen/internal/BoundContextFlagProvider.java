package com.flagzen.internal;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.FlagProvider;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.OptionalInt;
import java.util.OptionalLong;

/**
 * {@link FlagProvider} wrapper behind a proxy returned by
 * {@link com.flagzen.FeatureDispatcher#resolve(Class, EvaluationContext)}: every lookup
 * uses the bound context, whatever the thread carries, so the explicit context beats
 * accessor, scoped and default context (ADR-011).
 *
 * <p>Each method calls the delegate's same-typed contextful method, never a
 * {@link FlagProvider} default, so a provider's own override is always honoured.
 */
final class BoundContextFlagProvider implements FlagProvider {

    private final FlagProvider delegate;
    private final EvaluationContext context;

    BoundContextFlagProvider(FlagProvider delegate, EvaluationContext context) {
        this.delegate = delegate;
        this.context = context;
    }

    @Override
    public Optional<String> getString(String key) {
        return delegate.getString(key, context);
    }

    @Override
    public Optional<String> getString(String key, EvaluationContext ignored) {
        return delegate.getString(key, context);
    }

    @Override
    public Optional<Boolean> getBoolean(String key) {
        return delegate.getBoolean(key, context);
    }

    @Override
    public Optional<Boolean> getBoolean(String key, EvaluationContext ignored) {
        return delegate.getBoolean(key, context);
    }

    @Override
    public OptionalInt getInt(String key) {
        return delegate.getInt(key, context);
    }

    @Override
    public OptionalInt getInt(String key, EvaluationContext ignored) {
        return delegate.getInt(key, context);
    }

    @Override
    public OptionalLong getLong(String key) {
        return delegate.getLong(key, context);
    }

    @Override
    public OptionalLong getLong(String key, EvaluationContext ignored) {
        return delegate.getLong(key, context);
    }

    @Override
    public OptionalDouble getDouble(String key) {
        return delegate.getDouble(key, context);
    }

    @Override
    public OptionalDouble getDouble(String key, EvaluationContext ignored) {
        return delegate.getDouble(key, context);
    }
}
