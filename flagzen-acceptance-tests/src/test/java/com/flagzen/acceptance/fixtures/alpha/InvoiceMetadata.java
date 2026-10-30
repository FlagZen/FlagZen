package com.flagzen.acceptance.fixtures.alpha;

import com.flagzen.FallbackStrategy;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Hand-crafted FeatureMetadata for the same-simple-name bean naming tests.
 */
public class InvoiceMetadata implements FeatureMetadata<Invoice> {

    @Override
    public Class<Invoice> featureType() {
        return Invoice.class;
    }

    @Override
    public String flagKey() {
        return "invoice-alpha";
    }

    @Override
    public FallbackStrategy fallbackStrategy() {
        return FallbackStrategy.EXCEPTION;
    }

    @Override
    public Map<String, Supplier<Invoice>> variantSuppliers() {
        return Map.of("DEFAULT", () -> () -> "alpha");
    }

    @Override
    public Supplier<Invoice> defaultVariantSupplier() {
        return () -> () -> "alpha";
    }

    @Override
    public Invoice createProxy(FlagProvider flagProvider,
                               Map<String, Supplier<Invoice>> variants,
                               Supplier<Invoice> defaultVariant) {
        return () -> variants.get("DEFAULT").get().origin();
    }
}
