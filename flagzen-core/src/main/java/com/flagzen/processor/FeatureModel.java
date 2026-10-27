package com.flagzen.processor;

import com.flagzen.FallbackStrategy;
import com.flagzen.FeatureType;

import java.util.List;

/**
 * Compile-time model of a @Feature-annotated interface.
 *
 * <p>{@code declaredVariantValues} carries the constants of the interface's own
 * {@code Variant} enum, in declaration order, or an empty list when it declares none.
 * The feature's own compilation is the sole source of truth for what a feature declares;
 * it is generated onto the metadata so startup can judge a contribution from another
 * module against it, and a contribution never carries its target's declared values.
 */
record FeatureModel(
        String packageName,
        String interfaceName,
        String flagKey,
        FallbackStrategy fallbackStrategy,
        FeatureType featureType,
        List<MethodModel> methods,
        List<VariantModel> variants,
        String defaultVariantClassName,
        List<String> declaredVariantValues
) {

    /**
     * Backward-compatible constructor for STRING-typed features.
     */
    FeatureModel(String packageName, String interfaceName, String flagKey,
                 FallbackStrategy fallbackStrategy, List<MethodModel> methods,
                 List<VariantModel> variants, String defaultVariantClassName) {
        this(packageName, interfaceName, flagKey, fallbackStrategy, FeatureType.STRING,
                methods, variants, defaultVariantClassName, List.of());
    }

    /**
     * Constructor for a feature whose declared variant values are not being carried.
     */
    FeatureModel(String packageName, String interfaceName, String flagKey,
                 FallbackStrategy fallbackStrategy, FeatureType featureType, List<MethodModel> methods,
                 List<VariantModel> variants, String defaultVariantClassName) {
        this(packageName, interfaceName, flagKey, fallbackStrategy, featureType,
                methods, variants, defaultVariantClassName, List.of());
    }

    String proxyClassName() {
        return interfaceName + "_FlagZenProxy";
    }

    String metadataClassName() {
        return interfaceName + "_FlagZenMetadata";
    }

    /**
     * Returns true if any variant has an explicit dispatch order (order != Integer.MAX_VALUE).
     */
    boolean hasOrderedDispatch() {
        return variants.stream().anyMatch(v -> v.order() != Integer.MAX_VALUE);
    }
}
