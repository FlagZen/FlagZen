package com.flagzen.internal;

import com.flagzen.FlagZenException;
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
 * <p>Two claims are refused:
 *
 * <ul>
 *   <li>one (feature, variant value) claimed by two differently named classes -- dispatch
 *       for that value would otherwise reach an arbitrary one of them;</li>
 *   <li>a contributed value the feature's own {@code Variant} enum does not declare --
 *       such a value can never be dispatched, so the variant would never run.</li>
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
     * Refuses the classpath if any contributed variant cannot be admitted.
     *
     * @param metadataByType         the discovered metadata by feature type
     * @param contributionsByFeature the discovered contributions grouped by feature type
     * @throws FlagZenException listing every admission problem, if there is one
     */
    static void admit(Map<Class<?>, FeatureMetadata<?>> metadataByType,
                      Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature) {
        List<Problem> problems = new ArrayList<>();
        metadataByType.forEach((featureType, metadata) ->
                collectProblems(metadata, contributionsByFeature.getOrDefault(featureType, List.of()), problems));
        if (problems.isEmpty()) {
            return;
        }
        problems.sort(Comparator.comparing(Problem::featureTypeName)
                .thenComparing(Problem::variantValue)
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
        Map<String, Set<String>> claimantsByValue = new TreeMap<>();
        metadata.variantClassNames().forEach((variantValue, className) ->
                claim(claimantsByValue, variantValue, className));
        for (VariantContribution<?> contribution : contributions) {
            for (String variantValue : contribution.variantSuppliers().keySet()) {
                claim(claimantsByValue, variantValue, contribution.contributingClassName());
            }
        }

        List<String> declaredValues = metadata.declaredVariantValues().orElse(List.of());
        claimantsByValue.forEach((variantValue, claimants) -> {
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

    private static void claim(Map<String, Set<String>> claimantsByValue, String variantValue, String className) {
        claimantsByValue.computeIfAbsent(variantValue, key -> new TreeSet<>()).add(className);
    }

    private static String render(List<Problem> problems) {
        StringBuilder message = new StringBuilder("""
                WHAT: FlagZen found %d problem(s) admitting variant contributions on this \
                classpath, listed below.
                WHY: each listed claim would make dispatch for the named flag value reach \
                an arbitrary implementation or none at all, which is invisible from the \
                call site.
                HOW: fix every listed problem; each one states its own remedy. Startup is \
                refused until then, before any feature proxy exists."""
                .formatted(problems.size()));
        for (int index = 0; index < problems.size(); index++) {
            message.append("\n\n").append(problems.get(index).render(index + 1));
        }
        return message.toString();
    }

    /** What is wrong with one (feature, variant value) claim. */
    private enum Kind {
        DUPLICATE_VALUE,
        UNDECLARED_VALUE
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
            return renderUndeclared(number);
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
