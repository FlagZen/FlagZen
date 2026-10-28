package com.flagzen.acceptance.crossmodule.legacy;

import com.flagzen.FallbackStrategy;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.function.Supplier;

/**
 * Fixture fact: metadata of the generation this feature's module was built by. It reports
 * version 2 and overrides none of the version-3 members, so it genuinely cannot report
 * this feature's declared variant values, its value type, or whether it dispatches by
 * condition order -- the three facts every cross-module check reads.
 *
 * <p>Hand-written, because that is the only way to reach this state: see
 * {@link LegacyCheckout}.
 */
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

    /**
     * Dispatches on the merged variant map it is handed, so this fixture can tell the two
     * outcomes apart: a contribution that was MERGED is served from here, and a
     * contribution that was refused never reaches a proxy at all.
     */
    @Override
    public LegacyCheckout createProxy(FlagProvider flagProvider,
                                      Map<String, Supplier<LegacyCheckout>> variants,
                                      Supplier<LegacyCheckout> defaultVariant) {
        return () -> {
            String flagValue = flagProvider.getString("legacy-checkout").orElse(null);
            Supplier<LegacyCheckout> variant = flagValue == null ? null : variants.get(flagValue);
            if (variant == null) {
                variant = defaultVariant;
            }
            if (variant == null) {
                throw new IllegalStateException("unmatched: " + flagValue);
            }
            return variant.get().execute();
        };
    }

    /**
     * The version this whole fixture exists to report: 2, the generation that predates
     * every member the cross-module checks need.
     */
    @Override
    public int metadataVersion() {
        return 2;
    }
}
