package com.flagzen.acceptance.fixtures;

import com.flagzen.EvaluationContext;
import com.flagzen.FallbackStrategy;
import com.flagzen.FlagContext;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.OptionalInt;
import java.util.function.Supplier;

/**
 * Hand-crafted INT proxy for acceptance testing.
 * Simulates the dispatch logic the annotation processor would generate for INT-typed
 * features, including dispatch-event emission through the notifier's primitive
 * overload at every resolution exit path.
 */
class RetryStrategyProxy implements RetryStrategy {

    private final FlagProvider flagProvider;
    private final Map<Integer, Supplier<RetryStrategy>> variants;
    private final Supplier<RetryStrategy> defaultVariant;
    private final FallbackStrategy fallbackStrategy;
    private final DispatchHookNotifier notifier;

    RetryStrategyProxy(FlagProvider flagProvider,
                       Map<Integer, Supplier<RetryStrategy>> variants,
                       Supplier<RetryStrategy> defaultVariant) {
        this(flagProvider, variants, defaultVariant, FallbackStrategy.EXCEPTION, DispatchHookNotifier.NOOP);
    }

    RetryStrategyProxy(FlagProvider flagProvider,
                       Map<Integer, Supplier<RetryStrategy>> variants,
                       Supplier<RetryStrategy> defaultVariant,
                       FallbackStrategy fallbackStrategy,
                       DispatchHookNotifier notifier) {
        this.flagProvider = flagProvider;
        this.variants = variants;
        this.defaultVariant = defaultVariant;
        this.fallbackStrategy = fallbackStrategy;
        this.notifier = notifier;
    }

    @Override
    public String execute() {
        RetryStrategy delegate = resolveVariant();
        if (delegate == null) {
            return null;
        }
        return delegate.execute();
    }

    private RetryStrategy resolveVariant() {
        EvaluationContext context = FlagContext.current();
        OptionalInt flagValue = (context != null)
                ? flagProvider.getInt("max-retries", context)
                : flagProvider.getInt("max-retries");

        if (flagValue.isPresent()) {
            Supplier<RetryStrategy> supplier = variants.get(flagValue.getAsInt());
            if (supplier != null) {
                notifier.dispatched("max-retries", DispatchOutcome.RESOLVED, flagValue.getAsInt());
                return supplier.get();
            }
        }

        if (defaultVariant != null) {
            if (flagValue.isPresent()) {
                notifier.dispatched("max-retries", DispatchOutcome.DEFAULT_VARIANT, flagValue.getAsInt());
            } else {
                notifier.dispatched("max-retries", DispatchOutcome.DEFAULT_VARIANT, null, null);
            }
            return defaultVariant.get();
        }

        if (fallbackStrategy == FallbackStrategy.NOOP) {
            if (flagValue.isPresent()) {
                notifier.dispatched("max-retries", DispatchOutcome.NOOP_FALLBACK, flagValue.getAsInt());
            } else {
                notifier.dispatched("max-retries", DispatchOutcome.NOOP_FALLBACK, null, null);
            }
            return null;
        }

        if (flagValue.isEmpty()) {
            notifier.dispatched("max-retries", DispatchOutcome.FLAG_MISSING, null, null);
            throw UnmatchedVariantException.noFlagValue("max-retries");
        }
        notifier.dispatched("max-retries", DispatchOutcome.UNMATCHED_VALUE, flagValue.getAsInt());
        throw new UnmatchedVariantException("max-retries", String.valueOf(flagValue.getAsInt()), variants.keySet());
    }
}
