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
 *
 * <p>{@code crossModuleDeclared} carries the author's declaration that this feature's
 * variants arrive from other modules (ADR-032). It is read off the feature's own
 * interface, never inferred, and it is generated onto the metadata because the startup
 * completeness severity rule depends on it and {@code @Feature} is CLASS-retained, so the
 * runtime has no other channel for the fact.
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
        List<String> declaredVariantValues,
        boolean crossModuleDeclared
) {

    /**
     * Backward-compatible constructor for STRING-typed features.
     */
    FeatureModel(String packageName, String interfaceName, String flagKey,
                 FallbackStrategy fallbackStrategy, List<MethodModel> methods,
                 List<VariantModel> variants, String defaultVariantClassName) {
        this(packageName, interfaceName, flagKey, fallbackStrategy, FeatureType.STRING,
                methods, variants, defaultVariantClassName, List.of(), false);
    }

    /**
     * Constructor for a feature whose declared variant values are not being carried.
     */
    FeatureModel(String packageName, String interfaceName, String flagKey,
                 FallbackStrategy fallbackStrategy, FeatureType featureType, List<MethodModel> methods,
                 List<VariantModel> variants, String defaultVariantClassName) {
        this(packageName, interfaceName, flagKey, fallbackStrategy, featureType,
                methods, variants, defaultVariantClassName, List.of(), false);
    }

    String proxyClassName() {
        return interfaceName + "_FlagZenProxy";
    }

    String metadataClassName() {
        return interfaceName + "_FlagZenMetadata";
    }

    /**
     * Returns true if any variant has an explicit dispatch order (order != Integer.MAX_VALUE)
     * or a condition. A condition can only be evaluated by the ordered proxy, so a feature
     * with one dispatches in order even when no variant names an order -- otherwise the
     * condition would be silently ignored.
     */
    boolean hasOrderedDispatch() {
        return variants.stream().anyMatch(v -> v.order() != Integer.MAX_VALUE || v.condition() != null);
    }
}
