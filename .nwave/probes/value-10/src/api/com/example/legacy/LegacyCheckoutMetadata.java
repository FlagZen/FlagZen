package com.example.legacy;

import com.flagzen.FallbackStrategy;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.function.Supplier;

/** Hand-written metadata standing in for FlagZen 1.1.x generated output. */
public class LegacyCheckoutMetadata implements FeatureMetadata<LegacyCheckout> {

    @Override
    public Class<LegacyCheckout> featureType() {
        return LegacyCheckout.class;
    }

    @Override
    public String flagKey() {
        return "legacy-checkout";
    }

    @Override
    public FallbackStrategy fallbackStrategy() {
        return FallbackStrategy.EXCEPTION;
    }

    @Override
    public Map<String, Supplier<LegacyCheckout>> variantSuppliers() {
        return Map.of("CLASSIC", ClassicLegacyCheckout::new);
    }

    @Override
    public Supplier<LegacyCheckout> defaultVariantSupplier() {
        return null;
    }

    @Override
    public LegacyCheckout createProxy(FlagProvider flagProvider,
                                      Map<String, Supplier<LegacyCheckout>> variants,
                                      Supplier<LegacyCheckout> defaultVariant) {
        return () -> {
            String value = flagProvider.getString("legacy-checkout").orElse(null);
            Supplier<LegacyCheckout> supplier = variants.get(value);
            if (supplier == null) {
                throw new IllegalStateException("unmatched: " + value);
            }
            return supplier.get().checkout();
        };
    }

    @Override
    public int metadataVersion() {
        return 2;
    }
}
