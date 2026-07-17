package com.flagzen.acceptance.fixtures;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Hand-crafted FeatureMetadata for PaymentRetry acceptance tests.
 */
public class PaymentRetryMetadata implements FeatureMetadata<PaymentRetry> {

    @Override
    public Class<PaymentRetry> featureType() {
        return PaymentRetry.class;
    }

    @Override
    public String flagKey() {
        return "payment-retry";
    }

    @Override
    public FallbackStrategy fallbackStrategy() {
        return FallbackStrategy.EXCEPTION;
    }

    @Override
    public Map<String, Supplier<PaymentRetry>> variantSuppliers() {
        return Map.of("STANDARD", StandardPaymentRetry::new);
    }

    @Override
    public Supplier<PaymentRetry> defaultVariantSupplier() {
        return null;
    }

    @Override
    public PaymentRetry createProxy(FlagProvider flagProvider,
                                    Map<String, Supplier<PaymentRetry>> variants,
                                    Supplier<PaymentRetry> defaultVariant) {
        return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
    }

    @Override
    public PaymentRetry createProxy(FlagProvider flagProvider,
                                    Map<String, Supplier<PaymentRetry>> variants,
                                    Supplier<PaymentRetry> defaultVariant,
                                    DispatchHookNotifier notifier) {
        return new PaymentRetryProxy(flagProvider, variants, defaultVariant, notifier);
    }

    @Override
    public int metadataVersion() {
        return 2;
    }
}
