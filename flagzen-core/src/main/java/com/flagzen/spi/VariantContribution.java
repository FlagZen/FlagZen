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
     * @return the contributed suppliers by variant key
     */
    Map<String, Supplier<T>> variantSuppliers();
}
