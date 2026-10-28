package com.flagzen.spi;

import java.util.Map;
import java.util.function.Supplier;

/**
 * SPI through which a module announces the variants it contributes to a feature
 * compiled elsewhere.
 *
 * <p>A feature's own module cannot see its contributors: the dependency points the
 * other way. So the variant announces itself. The annotation processor generates one
 * implementation per {@code (@Variant class, target feature)} pair, in the variant's
 * OWN package, and registers it in
 * {@code META-INF/services/com.flagzen.spi.VariantContribution}. Same package is what
 * lets the generated class expose a compiled {@code X::new} supplier even for a
 * package-private variant, so the cross-module and package-private cases are served
 * by one mechanism with no generation-time branching.
 *
 * <p>Contributions are discovered once at startup and merged into a feature's variant
 * map once, when that feature's proxy is first created. Nothing on the dispatch path
 * reads this SPI.
 *
 * @param <T> the feature interface type this contribution serves
 */
public interface VariantContribution<T> {

    /**
     * Returns the feature interface this contribution serves.
     *
     * @return the target feature type
     */
    Class<T> featureType();

    /**
     * Returns the fully qualified name of the contributing {@code @Variant} class.
     *
     * <p>The merge uses this name, not the supplier identity, to tell "the same variant
     * announced twice" from "two different classes claiming one value": a generated
     * supplier is a fresh lambda on every classpath entry, so suppliers are never equal.
     *
     * @return the contributing class name
     */
    String contributingClassName();

    /**
     * Returns the suppliers this class contributes, keyed by canonical variant value.
     *
     * <p>One class can carry several keys, because one {@code @Variant} annotation may
     * declare several values for the same feature.
     *
     * <p>For a typed feature each key must be the canonical form of a value of the
     * feature's declared type, as {@link VariantKey} renders it; startup refuses any
     * other form.
     *
     * @return the contributed suppliers by variant key
     * @see VariantKey
     */
    Map<String, Supplier<T>> variantSuppliers();

    /**
     * Returns true when the target feature's own source was being compiled alongside this
     * variant.
     *
     * <p>This is one property, not a module name: the feature's {@code @Feature} element
     * was present in the SAME annotation-processing round as this variant. That is exactly
     * the condition under which the feature pass collected this variant into the feature's
     * own model and baked it into the feature's generated proxy. When it is false, nothing
     * in the feature's proxy knows this variant exists.
     *
     * <p>Abstract rather than defaulted, deliberately. Defaulting it to true would silently
     * drop a genuine cross-module contribution to a condition-ordered feature; defaulting it
     * to false would wrongly refuse every same-module ordered variant that exists today.
     * Neither mistake is observable from the call site, so neither is a safe default.
     *
     * @return true when the target feature was visible in source at compile time
     */
    boolean featureVisibleAtCompileTime();

    /**
     * Returns true when the contributing {@code @Variant} declares a dispatch order or a
     * condition of its own.
     *
     * <p>The carrier a contribution travels on is a map from variant value to supplier. It
     * can hold neither an order nor a predicate, so a declared one could never be honoured.
     * Startup refuses such a contribution from another module rather than merging it as if
     * the attribute had not been written.
     *
     * <p>Abstract for the same reason as {@link #featureVisibleAtCompileTime()}: a false
     * default would silently discard a declared predicate.
     *
     * @return true when the contributing variant declares an order or a condition
     */
    boolean declaresConditionOrOrder();
}
