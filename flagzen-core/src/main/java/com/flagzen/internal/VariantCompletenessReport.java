package com.flagzen.internal;

import com.flagzen.spi.FeatureMetadata;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/**
 * Reports, while the feature catalog is built, every variant value a feature DECLARES
 * that no module on the assembled classpath implements.
 *
 * <p>Before cross-module contribution, a feature's own compilation could prove its
 * coverage: every {@code @Variant} of it was in that same compilation. Once the
 * implementations may live in another module that proof is no longer available at compile
 * time, and without this report the gap would first be met as a dispatch that fails for
 * whoever happens to set that flag value. The report moves it to startup.
 *
 * <p>Purely additive: it never alters the merged variant map, never changes dispatch and
 * never refuses startup. A declared value it names still dispatches exactly as the
 * feature's own fallback strategy says.
 *
 * <p>Separate from {@link FeatureCatalog} because the catalog owns discovery and the
 * merge; which gaps are worth an operator's attention, and how they are worded, is a
 * second responsibility.
 */
final class VariantCompletenessReport {

    private static final System.Logger LOGGER = System.getLogger("com.flagzen");

    private VariantCompletenessReport() {
    }

    /**
     * Logs one WARNING per incomplete feature, in discovery order.
     *
     * <p>Bound to ONE catalog build and not deduplicated across the process: a warn-once
     * cache would make the report's visibility depend on which catalog happened to be
     * built first in a shared JVM. An application that builds two catalogs sees the report
     * twice, which is honest -- it built two.
     *
     * @param allMetadata       every discovered metadata, in discovery order
     * @param implementedValues the variant values the MERGED catalog serves for a feature,
     *                          applied only to a feature that could be reported. Metadata
     *                          reporting no declared values -- generated before 1.2.0, or
     *                          hand-written -- is therefore never read here and keeps the
     *                          first-proxy timing of ADR-031 decision 7; metadata that does
     *                          report declared values has its own supplier map read at
     *                          catalog build
     */
    static void report(Collection<FeatureMetadata<?>> allMetadata,
                       Function<FeatureMetadata<?>, Set<String>> implementedValues) {
        allMetadata.forEach(metadata -> reportFeature(metadata, implementedValues));
    }

    /**
     * Judges one feature against the merged catalog.
     *
     * <p>Two kinds of feature are skipped with no record at all, mirroring the
     * compile-time rule:
     *
     * <ul>
     *   <li>one whose metadata reports no declared values -- generated before FlagZen
     *       1.2.0, or hand-written. "Unknown" is not "none", and a warning would assert a
     *       fact the runtime does not hold;</li>
     *   <li>one that ships a {@code @DefaultVariant} -- the default answers for every
     *       value no variant claims, which is why the compile-time coverage check also
     *       stays silent for it.</li>
     * </ul>
     */
    private static void reportFeature(FeatureMetadata<?> metadata,
                                      Function<FeatureMetadata<?>, Set<String>> implementedValues) {
        List<String> declared = metadata.declaredVariantValues().orElse(List.of());
        if (declared.isEmpty() || metadata.defaultVariantSupplier() != null) {
            return;
        }
        Set<String> implemented = implementedValues.apply(metadata);
        List<String> missing = declared.stream().filter(value -> !implemented.contains(value)).toList();
        if (missing.isEmpty()) {
            return;
        }
        List<String> found = declared.stream().filter(implemented::contains).toList();
        LOGGER.log(System.Logger.Level.WARNING, () -> render(metadata, missing, found));
    }

    /**
     * Renders one feature's gap.
     *
     * <p>Both lists are rendered in the feature's DECLARATION order -- the order the
     * operator reads in the {@code Variant} enum, and the only order that is a function of
     * the source rather than of a map's iteration or of classpath order. They partition
     * the declared values: each declared value appears in exactly one of them.
     */
    private static String render(FeatureMetadata<?> metadata, List<String> missing, List<String> found) {
        return """
                WHAT: flag '%s' (feature %s) declares the variant value(s) %s, which no \
                module on this classpath implements; implemented: %s.
                WHY: neither the feature's own module nor any module contributing to it \
                carries an implementation for those values, so a dispatch that selects one \
                of them cannot reach one either.
                HOW: write a @Variant in any module for each value listed above, or give \
                the feature a @DefaultVariant to answer for them, or remove the value from \
                the Variant enum when nothing is meant to serve it."""
                .formatted(metadata.flagKey(), metadata.featureType().getName(),
                        String.join(", ", missing),
                        found.isEmpty() ? "(none)" : String.join(", ", found));
    }
}
