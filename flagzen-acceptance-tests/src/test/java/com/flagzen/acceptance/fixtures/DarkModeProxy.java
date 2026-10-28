package com.flagzen.acceptance.fixtures;

import com.flagzen.FallbackStrategy;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Hand-crafted proxy for DarkMode acceptance tests.
 * Simulates the dispatch logic the annotation processor would generate,
 * including NOOP fallback strategy support and dispatch-event emission
 * through {@link DispatchHookNotifier} at every resolution exit path.
 */
class DarkModeProxy implements DarkMode {

    private final FlagProvider flagProvider;
    private final Map<String, Supplier<DarkMode>> variants;
    private final Supplier<DarkMode> defaultVariant;
    private final FallbackStrategy fallbackStrategy;
    private final DispatchHookNotifier notifier;

    DarkModeProxy(FlagProvider flagProvider,
                  Map<String, Supplier<DarkMode>> variants,
                  Supplier<DarkMode> defaultVariant,
                  FallbackStrategy fallbackStrategy,
                  DispatchHookNotifier notifier) {
        this.flagProvider = flagProvider;
        this.variants = variants;
        this.defaultVariant = defaultVariant;
        this.fallbackStrategy = fallbackStrategy;
        this.notifier = notifier;
    }

    @Override
    public void apply() {
        DarkMode delegate = resolveVariant();
        if (delegate != null) {
            delegate.apply();
        }
    }

    @Override
    public boolean isEnabled() {
        DarkMode delegate = resolveVariant();
        if (delegate != null) {
            return delegate.isEnabled();
        }
        return false;
    }

    private DarkMode resolveVariant() {
        String flagValue = flagProvider.getString("dark-mode").orElse(null);
        if (flagValue != null) {
            Supplier<DarkMode> supplier = variants.get(flagValue);
            if (supplier != null) {
                notifier.dispatched("dark-mode", DispatchOutcome.RESOLVED, flagValue, flagValue);
                return supplier.get();
            }
        }
        if (defaultVariant != null) {
            notifier.dispatched("dark-mode", DispatchOutcome.DEFAULT_VARIANT, null, flagValue);
            return defaultVariant.get();
        }
        if (fallbackStrategy == FallbackStrategy.NOOP) {
            notifier.dispatched("dark-mode", DispatchOutcome.NOOP_FALLBACK, null, flagValue);
            return null;
        }
        if (flagValue == null) {
            notifier.dispatched("dark-mode", DispatchOutcome.FLAG_MISSING, null, null);
            throw UnmatchedVariantException.noFlagValue("dark-mode");
        }
        notifier.dispatched("dark-mode", DispatchOutcome.UNMATCHED_VALUE, null, flagValue);
        throw new UnmatchedVariantException("dark-mode", flagValue, variants.keySet());
    }
}
