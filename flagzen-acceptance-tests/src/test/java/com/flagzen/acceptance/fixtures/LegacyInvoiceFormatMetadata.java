package com.flagzen.acceptance.fixtures;

import com.flagzen.FallbackStrategy;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Hand-crafted FeatureMetadata for the dead-flag report acceptance tests.
 *
 * <p>Inventory-only fixture: it exists so the compiled {@code ServiceLoader}
 * registry contains a feature that no scenario ever dispatches. Creating its
 * proxy fails loudly -- if a future scenario resolves this feature, that
 * scenario must first give the fixture a real proxy.
 */
public class LegacyInvoiceFormatMetadata implements FeatureMetadata<LegacyInvoiceFormat> {

    @Override
    public Class<LegacyInvoiceFormat> featureType() {
        return LegacyInvoiceFormat.class;
    }

    @Override
    public String flagKey() {
        return "legacy-invoice-format";
    }

    @Override
    public FallbackStrategy fallbackStrategy() {
        return FallbackStrategy.EXCEPTION;
    }

    @Override
    public Map<String, Supplier<LegacyInvoiceFormat>> variantSuppliers() {
        return Map.of("LEGACY", () -> () -> "LegacyInvoice");
    }

    @Override
    public Supplier<LegacyInvoiceFormat> defaultVariantSupplier() {
        return null;
    }

    @Override
    public LegacyInvoiceFormat createProxy(FlagProvider flagProvider,
                                           Map<String, Supplier<LegacyInvoiceFormat>> variants,
                                           Supplier<LegacyInvoiceFormat> defaultVariant) {
        throw new UnsupportedOperationException(
                "LegacyInvoiceFormat is an inventory-only fixture; no scenario dispatches it."
                        + " To dispatch it, first implement a real proxy in"
                        + " LegacyInvoiceFormatMetadata.createProxy");
    }

    @Override
    public int metadataVersion() {
        return 2;
    }
}
