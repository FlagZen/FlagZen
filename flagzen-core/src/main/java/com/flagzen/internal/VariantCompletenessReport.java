package com.flagzen.internal;

import com.flagzen.FallbackStrategy;
import com.flagzen.FlagZenException;
import com.flagzen.spi.FeatureMetadata;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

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
 * <p>It never alters the merged variant map and never changes dispatch. For all but one
 * combination it is purely additive, and a declared value it names still dispatches
 * exactly as the feature's own fallback strategy says. The exception is the REQUIRED
 * promise a cross-module declaration deferred to startup: that one is refused rather than
 * logged, because the feature's own module was allowed to compile without proving its
 * totality precisely on the understanding that this check would make it (ADR-032).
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
     * Logs one WARNING per incomplete feature, in feature type name order, so the records
     * do not depend on the order the classpath was read in.
     *
     * <p>Bound to ONE catalog build and not deduplicated across the process: a warn-once
     * cache would make the report's visibility depend on which catalog happened to be
     * built first in a shared JVM. An application that builds two catalogs sees the report
     * twice, which is honest -- it built two.
     *
     * @param allMetadata       every discovered metadata, in discovery order
     * @param implementedValues the variant values the MERGED catalog serves for a feature,
     *                          applied only to a feature that could be reported. Metadata
     *                          reporting no declared values -- generated before 2.0.0, or
     *                          hand-written -- is therefore never read here and keeps the
     *                          first-proxy timing of ADR-031 decision 7; metadata that does
     *                          report declared values has its own supplier map read at
     *                          catalog build
     * @param contributedDefault whether another module contributes a default for a feature,
     *                           so a default that survives the merge is recognised wherever
     *                           it was compiled
     * @throws FlagZenException naming every REQUIRED feature declared cross-module whose
     *         declared values are still unimplemented, sorted by feature type name, after
     *         the warnings for every other incomplete feature have been logged
     */
    static void report(Collection<FeatureMetadata<?>> allMetadata,
                       Function<FeatureMetadata<?>, Set<String>> implementedValues,
                       Predicate<FeatureMetadata<?>> contributedDefault) {
        List<String> refusals = new ArrayList<>();
        allMetadata.stream()
                .sorted(Comparator.comparing(metadata -> metadata.featureType().getName()))
                .forEach(metadata -> reportFeature(metadata, implementedValues, contributedDefault, refusals));
        if (refusals.size() == 1) {
            throw new FlagZenException(refusals.get(0));
        }
        if (!refusals.isEmpty()) {
            StringBuilder message = new StringBuilder("""
                    WHAT: %d REQUIRED features declared cross-module have declared values no \
                    module on this classpath implements, listed below.
                    WHY: each declared that its variants arrive from other modules, so its own \
                    build could not prove that every declared value is served; that proof is \
                    owed at startup and this classpath does not carry it.
                    HOW: fix every listed feature; each entry states its own remedy."""
                    .formatted(refusals.size()));
            for (int index = 0; index < refusals.size(); index++) {
                message.append("\n\n").append(index + 1).append(". ").append(refusals.get(index));
            }
            throw new FlagZenException(message.toString());
        }
    }

    /**
     * Judges one feature against the merged catalog.
     *
     * <p>Two kinds of feature are skipped with no record at all, mirroring the
     * compile-time rule:
     *
     * <ul>
     *   <li>one whose metadata reports no declared values -- generated before FlagZen
     *       2.0.0, or hand-written. "Unknown" is not "none", and a warning would assert a
     *       fact the runtime does not hold;</li>
     *   <li>one with a {@code @DefaultVariant}, its own or contributed from another
     *       module -- the default answers for every value no variant claims, which is why
     *       the compile-time coverage check also stays silent for it.</li>
     * </ul>
     */
    private static void reportFeature(FeatureMetadata<?> metadata,
                                      Function<FeatureMetadata<?>, Set<String>> implementedValues,
                                      Predicate<FeatureMetadata<?>> contributedDefault,
                                      List<String> refusals) {
        List<String> declared = metadata.declaredVariantValues().orElse(List.of());
        if (declared.isEmpty() || metadata.defaultVariantSupplier() != null
                || contributedDefault.test(metadata)) {
            return;
        }
        Set<String> implemented = implementedValues.apply(metadata);
        List<String> missing = declared.stream().filter(value -> !implemented.contains(value)).toList();
        if (missing.isEmpty()) {
            return;
        }
        List<String> found = declared.stream().filter(implemented::contains).toList();
        if (refusable(metadata)) {
            refusals.add(refusal(metadata, missing, found));
            return;
        }
        LOGGER.log(System.Logger.Level.WARNING, () -> render(metadata, missing, found));
    }

    /**
     * Decides whether this feature's gap is a refusal rather than a record.
     *
     * <p>Both conditions are load-bearing. REQUIRED is the only fallback that promises
     * totality, so a non-REQUIRED feature with the identical gap promised nothing and must
     * still start. The cross-module declaration is what moved the proof here: a feature
     * that declared nothing and uses REQUIRED without a default already failed its own
     * compilation unless every declared value was covered there, so this branch could
     * never fire for it -- and a warning is the honest outcome when the runtime cannot
     * verify the premise a refusal would rest on.
     *
     * <p>The absence of a default is already established by the caller, which skips any
     * feature whose metadata reports one.
     */
    private static boolean refusable(FeatureMetadata<?> metadata) {
        return metadata.fallbackStrategy() == FallbackStrategy.REQUIRED
                && metadata.crossModuleDeclared();
    }

    /**
     * Renders the same gap as a refusal.
     *
     * <p>Deliberately the completeness vocabulary raised in severity, not a second
     * language for one rule: the same two partitioned lists in the same declaration
     * order, the same {@code implemented:} literal, and the same three remedies. What
     * changes is the WHY -- this feature promised totality and that promise is now
     * unkeepable -- and the fact that the application stops.
     */
    private static String refusal(FeatureMetadata<?> metadata, List<String> missing,
                                  List<String> found) {
        return """
                WHAT: flag '%s' (feature %s) uses REQUIRED fallback and declares the variant \
                value(s) %s, which no module on this classpath implements; implemented: %s.
                WHY: the feature declared that its variants arrive from other modules, which \
                is what allowed its own module to compile without proving that every declared \
                value can be served. That proof is owed here instead, and this classpath does \
                not carry it -- REQUIRED means a dispatch selecting one of those values has \
                nothing to reach, so startup stops rather than letting the application serve \
                traffic it cannot answer.
                HOW: write a @Variant in any module for each value listed above, or give the \
                feature a @DefaultVariant to answer for them, or remove the value from the \
                Variant enum when nothing is meant to serve it."""
                .formatted(metadata.flagKey(), metadata.featureType().getName(),
                        String.join(", ", missing),
                        found.isEmpty() ? "(none)" : String.join(", ", found));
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
