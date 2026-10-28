package com.flagzen.spi;

import java.util.function.Supplier;

/**
 * SPI through which a module announces the {@code @DefaultVariant} it contributes to a
 * feature compiled elsewhere.
 *
 * <p>A feature's own module cannot see its contributors: the dependency points the
 * other way. So the default announces itself. The annotation processor generates one
 * implementation per {@code (@DefaultVariant class, target feature)} pair, in the
 * DEFAULT class's own package, and registers it in
 * {@code META-INF/services/com.flagzen.spi.DefaultVariantContribution}. Same package is
 * what lets the generated class expose a compiled {@code X::new} supplier even for a
 * package-private default class, so the cross-module and package-private cases are
 * served by one mechanism with no generation-time branching.
 *
 * <p>Deliberately a SECOND interface rather than an extra member on
 * {@link VariantContribution}. That shape carries an abstract {@code variantKey}-indexed
 * supplier map, so a default-only contribution would have to announce itself under an
 * empty or null key -- a representable invalid state standing for "no key". A class that
 * is both a {@code @Variant} and the {@code @DefaultVariant} of one feature generates one
 * contribution of each kind instead, so no shape ever carries a both-or-neither flag.
 *
 * <p>Contributions are discovered once at startup and merged into a feature's single
 * default slot while the catalog is built. Nothing on the dispatch path reads this SPI.
 *
 * @param <T> the feature interface type this contribution serves
 */
public interface DefaultVariantContribution<T> {

    /**
     * Returns the feature interface this contribution serves.
     *
     * @return the target feature type
     */
    Class<T> featureType();

    /**
     * Returns the fully qualified name of the contributing {@code @DefaultVariant} class.
     *
     * <p>The merge uses this name, not the supplier identity, to tell "the same default
     * announced twice" from "two modules disagreeing about the default": a generated
     * supplier is a fresh lambda on every classpath entry, so suppliers are never equal.
     * It is also what the refusal reports, sorted, so the message is a function of the
     * classpath's content and never of the order it is read in.
     *
     * @return the contributing class name
     */
    String contributingClassName();

    /**
     * Returns the supplier of the contributed default instance.
     *
     * <p>A compiled {@code X::new} method reference, never a reflective lookup, so a
     * contributed default adds no reflection to proxy construction.
     *
     * @return the default variant supplier
     */
    Supplier<T> supplier();
}
