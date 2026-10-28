package com.flagzen.internal;

import com.flagzen.FlagZenException;
import com.flagzen.spi.DefaultVariantContribution;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.VariantContribution;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

/**
 * Decides whether the variant claims a classpath carries can be admitted, and renders
 * the one refusal that reports every claim it cannot.
 *
 * <p>Three claims are refused:
 *
 * <ul>
 *   <li>one (feature, variant value) claimed by two differently named classes -- dispatch
 *       for that value would otherwise reach an arbitrary one of them;</li>
 *   <li>a contributed value the feature's own {@code Variant} enum does not declare --
 *       such a value can never be dispatched, so the variant would never run;</li>
 *   <li>one feature's DEFAULT slot claimed by two differently named classes -- the
 *       fallback served would otherwise be whichever module the classpath was read from
 *       first.</li>
 * </ul>
 *
 * <p>The fold is a union into a SET of contributing class names per (feature, value).
 * Set union is associative, commutative and idempotent, so an identical class name
 * discovered twice deduplicates and the result cannot depend on the order
 * {@link java.util.ServiceLoader} happens to read the classpath in. Every problem is
 * collected in one pass and reported in one refusal, so an operator fixes a
 * mis-assembled classpath in one startup cycle rather than one cycle per defect.
 *
 * <p>Separate from {@link FeatureCatalog} because the catalog already owns discovery and
 * the merge; the problem model and its wording are a second responsibility.
 */
final class VariantAdmission {

    private VariantAdmission() {
    }

    /**
     * Refuses the classpath if any contributed variant or default cannot be admitted.
     *
     * @param metadataByType         the discovered metadata by feature type
     * @param contributionsByFeature the discovered variant contributions grouped by feature type
     * @param defaultsByFeature      the discovered default contributions grouped by feature type
     * @throws FlagZenException listing every admission problem, if there is one
     */
    static void admit(Map<Class<?>, FeatureMetadata<?>> metadataByType,
                      Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature,
                      Map<Class<?>, List<DefaultVariantContribution<?>>> defaultsByFeature) {
        List<Problem> problems = new ArrayList<>();
        metadataByType.forEach((featureType, metadata) -> {
            collectProblems(metadata, contributionsByFeature.getOrDefault(featureType, List.of()), problems);
            collectDefaultProblems(metadata, defaultsByFeature.getOrDefault(featureType, List.of()), problems);
        });
        if (problems.isEmpty()) {
            return;
        }
        problems.sort(Comparator.comparing(Problem::featureTypeName)
                .thenComparing(Problem::variantValue, Comparator.nullsFirst(Comparator.naturalOrder()))
                .thenComparing(Problem::kind));
        throw new FlagZenException(render(problems));
    }

    /**
     * Folds one feature's own variant class names and every contribution to it into the
     * claims for each variant value, then judges those claims.
     */
    private static void collectProblems(FeatureMetadata<?> metadata,
                                        List<VariantContribution<?>> contributions,
                                        List<Problem> problems) {
        // Null-tolerant: a hand-written contribution can carry a null key, which must reach
        // the refusal below rather than crash the fold.
        Map<String, Set<String>> claimantsByValue = new TreeMap<>(Comparator.nullsFirst(Comparator.naturalOrder()));
        metadata.variantClassNames().forEach((variantValue, className) ->
                claim(claimantsByValue, variantValue, className));
        for (VariantContribution<?> contribution : contributions) {
            for (String variantValue : contribution.variantSuppliers().keySet()) {
                claim(claimantsByValue, variantValue, contribution.contributingClassName());
            }
        }

        List<String> declaredValues = metadata.declaredVariantValues().orElse(List.of());
        claimantsByValue.forEach((variantValue, claimants) -> {
            if (variantValue == null) {
                // No variant value is null, and the merged map cannot hold a null key, so
                // this is refused whatever the feature declares.
                problems.add(new Problem(Kind.NULL_VALUE, metadata, null,
                        List.copyOf(claimants), declaredValues));
                return;
            }
            if (claimants.size() > 1) {
                problems.add(new Problem(Kind.DUPLICATE_VALUE, metadata, variantValue,
                        List.copyOf(claimants), declaredValues));
            }
            // The membership rule mirrors the compile-time one exactly: it applies only
            // where the feature declares a Variant enum with constants. A feature that
            // declares none constrains nothing here either.
            if (!declaredValues.isEmpty() && !declaredValues.contains(variantValue)) {
                problems.add(new Problem(Kind.UNDECLARED_VALUE, metadata, variantValue,
                        List.copyOf(claimants), declaredValues));
            }
        });
    }

    /**
     * Folds every claimant of one feature's single DEFAULT slot and judges them by exactly
     * the rule {@link #collectProblems} applies to a variant value: union into a set of
     * contributing class names, then refuse when two or more DISTINCT names remain.
     *
     * <p>The claimants are the feature's own baked default, when its class name is known,
     * plus every discovered default contribution. Every feature whose own module holds its
     * {@code @DefaultVariant} therefore has TWO claims and ONE name, which is what keeps a
     * build that is correct today admitted.
     *
     * <p>A metadata that does NOT report its default's class name contributes no claim at
     * all. Unknown is treated as not comparable rather than as a name, because that is
     * every metadata generated before FlagZen 2.0.0 and every hand-written one: counting
     * it would refuse a classpath over a name nobody can read. Variant contributions to
     * older generated metadata are refused earlier; default contributions are not, and
     * one competing with such an unnamed default is reported when the proxy is built.
     */
    private static void collectDefaultProblems(FeatureMetadata<?> metadata,
                                               List<DefaultVariantContribution<?>> defaults,
                                               List<Problem> problems) {
        if (defaults.isEmpty()) {
            return;
        }
        Set<String> claimants = new TreeSet<>();
        String ownDefault = metadata.defaultVariantClassName();
        if (ownDefault != null) {
            claimants.add(ownDefault);
        }
        defaults.forEach(contribution -> claimants.add(contribution.contributingClassName()));
        if (claimants.size() <= 1) {
            return;
        }
        problems.add(new Problem(Kind.DUPLICATE_DEFAULT, metadata, "",
                List.copyOf(claimants), List.of()));
    }

    private static void claim(Map<String, Set<String>> claimantsByValue, String variantValue, String className) {
        claimantsByValue.computeIfAbsent(variantValue, key -> new TreeSet<>()).add(className);
    }

    private static String render(List<Problem> problems) {
        StringBuilder message = new StringBuilder("""
                WHAT: FlagZen found %d problem(s) admitting the variant and default \
                contributions on this classpath, listed below.
                WHY: each listed claim would make dispatch for the named feature reach an \
                arbitrary implementation or none at all, which is invisible from the call \
                site.
                HOW: fix every listed problem; each one states its own remedy. Startup is \
                refused until then, before any feature proxy exists."""
                .formatted(problems.size()));
        for (int index = 0; index < problems.size(); index++) {
            message.append("\n\n").append(problems.get(index).render(index + 1));
        }
        return message.toString();
    }

    /** What is wrong with one (feature, variant value) or (feature, default slot) claim. */
    private enum Kind {
        DUPLICATE_VALUE,
        UNDECLARED_VALUE,
        NULL_VALUE,
        DUPLICATE_DEFAULT
    }

    /**
     * One independently actionable admission problem, able to render itself as a
     * self-contained numbered entry carrying its own value, claimants and remedy.
     */
    private record Problem(Kind kind, String featureTypeName, String flagKey, String variantValue,
                           List<String> claimants, List<String> declaredValues) {

        Problem(Kind kind, FeatureMetadata<?> metadata, String variantValue,
                List<String> claimants, List<String> declaredValues) {
            this(kind, metadata.featureType().getName(), metadata.flagKey(), variantValue,
                    claimants, declaredValues);
        }

        String render(int number) {
            if (kind == Kind.DUPLICATE_VALUE) {
                return renderDuplicate(number);
            }
            if (kind == Kind.DUPLICATE_DEFAULT) {
                return renderDuplicateDefault(number);
            }
            if (kind == Kind.NULL_VALUE) {
                return renderNullValue(number);
            }
            return renderUndeclared(number);
        }

        /**
         * Renders the disputed default slot. The claimants arrive already sorted by their
         * fully qualified name, so this entry is a function of the classpath's CONTENT and
         * byte-identical whatever order the classpath was read in.
         */
        private String renderDuplicateDefault(int number) {
            return """
                    %d) the default variant of flag '%s' (feature %s) is claimed by more \
                    than one class: %s.
                       WHY: a feature can have only one default, and choosing between these \
                    claims would follow the order the classpath happens to be read in, so \
                    the fallback served would differ between environments while nothing in \
                    either run said so.
                       HOW: remove the @DefaultVariant from all but one module, leaving the \
                    single class that owns the decision."""
                    .formatted(number, flagKey, featureTypeName, String.join(", ", claimants));
        }

        private String renderDuplicate(int number) {
            return """
                    %d) variant value '%s' of flag '%s' (feature %s) is claimed by more than \
                    one class: %s.
                       WHY: only one class can serve a variant value, and choosing between \
                    them would follow the order the classpath happens to be read in, so \
                    dispatch would differ between environments.
                       HOW: remove one of the contributions, or give one of them a distinct \
                    variant value; when one claimant is the feature's own variant, change the \
                    contributing class."""
                    .formatted(number, variantValue, flagKey, featureTypeName, String.join(", ", claimants));
        }

        private String renderNullValue(int number) {
            return """
                    %d) a null variant value of flag '%s' (feature %s) is contributed by %s.
                       WHY: no flag value is null, so a variant keyed by null can never run, \
                    and the merged variant map cannot hold it.
                       HOW: key the contribution by the variant value it serves."""
                    .formatted(number, flagKey, featureTypeName, String.join(", ", claimants));
        }

        private String renderUndeclared(int number) {
            return """
                    %d) variant value '%s' of flag '%s' (feature %s) is contributed by %s, \
                    but the feature declares only: %s.
                       WHY: a value the feature does not declare can never be the active \
                    variant, so the contributed class would never run and the module that \
                    wrote it would never learn.
                       HOW: add the value to the Variant enum of %s, or correct the \
                    contribution to name one of the declared values."""
                    .formatted(number, variantValue, flagKey, featureTypeName,
                            String.join(", ", claimants), String.join(", ", declaredValues),
                            featureTypeName);
        }
    }
}
