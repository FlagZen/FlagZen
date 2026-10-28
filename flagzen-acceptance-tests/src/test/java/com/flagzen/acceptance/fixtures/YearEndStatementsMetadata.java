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
 * registry contains a seasonal feature that no scenario ever dispatches.
 * Creating its proxy fails loudly -- if a future scenario resolves this
 * feature, that scenario must first give the fixture a real proxy.
 */
public class YearEndStatementsMetadata implements FeatureMetadata<YearEndStatements> {

    @Override
    public Class<YearEndStatements> featureType() {
        return YearEndStatements.class;
    }

    @Override
    public String flagKey() {
        return "year-end-statements";
    }

    @Override
    public FallbackStrategy fallbackStrategy() {
        return FallbackStrategy.EXCEPTION;
    }

    @Override
    public Map<String, Supplier<YearEndStatements>> variantSuppliers() {
        return Map.of("ENABLED", () -> () -> "YearEndStatements");
    }

    @Override
    public Supplier<YearEndStatements> defaultVariantSupplier() {
        return null;
    }

    @Override
    public YearEndStatements createProxy(FlagProvider flagProvider,
                                         Map<String, Supplier<YearEndStatements>> variants,
                                         Supplier<YearEndStatements> defaultVariant) {
        throw new UnsupportedOperationException(
                "YearEndStatements is an inventory-only fixture; no scenario dispatches it."
                        + " To dispatch it, first implement a real proxy in"
                        + " YearEndStatementsMetadata.createProxy");
    }

    @Override
    public int metadataVersion() {
        return 2;
    }
}
