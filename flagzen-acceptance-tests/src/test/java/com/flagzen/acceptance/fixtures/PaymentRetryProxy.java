package com.flagzen.acceptance.fixtures;

import com.flagzen.UnmatchedVariantException;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Hand-crafted proxy for PaymentRetry acceptance tests.
 * Simulates the dispatch logic the annotation processor would generate,
 * including dispatch-event emission at every resolution exit path.
 */
class PaymentRetryProxy implements PaymentRetry {

    private final FlagProvider flagProvider;
    private final Map<String, Supplier<PaymentRetry>> variants;
    private final Supplier<PaymentRetry> defaultVariant;
    private final DispatchHookNotifier notifier;

    PaymentRetryProxy(FlagProvider flagProvider,
                      Map<String, Supplier<PaymentRetry>> variants,
                      Supplier<PaymentRetry> defaultVariant,
                      DispatchHookNotifier notifier) {
        this.flagProvider = flagProvider;
        this.variants = variants;
        this.defaultVariant = defaultVariant;
        this.notifier = notifier;
    }

    @Override
    public String execute() {
        return resolveVariant().execute();
    }

    private PaymentRetry resolveVariant() {
        String value = flagProvider.getString("payment-retry").orElse(null);
        if (value != null) {
            Supplier<PaymentRetry> supplier = variants.get(value);
            if (supplier != null) {
                notifier.dispatched("payment-retry", DispatchOutcome.RESOLVED, value, value);
                return supplier.get();
            }
        }
        if (defaultVariant != null) {
            notifier.dispatched("payment-retry", DispatchOutcome.DEFAULT_VARIANT, null, value);
            return defaultVariant.get();
        }
        if (value == null) {
            notifier.dispatched("payment-retry", DispatchOutcome.FLAG_MISSING, null, null);
            throw UnmatchedVariantException.noFlagValue("payment-retry");
        }
        notifier.dispatched("payment-retry", DispatchOutcome.UNMATCHED_VALUE, null, value);
        throw new UnmatchedVariantException("payment-retry", value, variants.keySet());
    }
}
