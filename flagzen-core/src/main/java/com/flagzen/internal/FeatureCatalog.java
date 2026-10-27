package com.flagzen.internal;

import com.flagzen.FlagZenException;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.VariantContribution;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Supplier;

/**
 * Single owner of the answer to "what features exist on this classpath".
 *
 * <p>Discovery was previously duplicated in three places -- the dispatcher, the
 * Spring registrar and the JUnit extension -- each running its own
 * {@link ServiceLoader} loop. They now all read one catalog, so there is one
 * answer rather than three independent ones.
 */
public final class FeatureCatalog {

    private static final System.Logger LOGGER = System.getLogger("com.flagzen");

    private final Map<Class<?>, FeatureMetadata<?>> metadataByType;
    private final Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature;

    private FeatureCatalog(Map<Class<?>, FeatureMetadata<?>> metadataByType,
                           Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature) {
        this.metadataByType = metadataByType;
        this.contributionsByFeature = contributionsByFeature;
    }

    /**
     * Builds the catalog from every {@link FeatureMetadata} and
     * {@link VariantContribution} provider visible to the current thread's context
     * class loader.
     *
     * <p>Both service loads run once here, at startup. Nothing in this class runs per
     * dispatch.
     *
     * @return the catalog of discovered features
     * @throws FlagZenException if two differently named metadata classes describe one
     *         feature, or if contributions cannot be admitted: two classes claim one variant
     *         value, or a contributed value is not declared by the feature's Variant enum
     */
    public static FeatureCatalog load() {
        return of(ServiceLoader.load(FeatureMetadata.class), ServiceLoader.load(VariantContribution.class));
    }

    /**
     * Builds the catalog from already-discovered providers, refusing them exactly as
     * {@link #load()} does. {@link #load()} is the only production caller; tests use it to
     * exercise discovery, admission and the merge without a classpath.
     */
    @SuppressWarnings("rawtypes")
    static FeatureCatalog of(Iterable<? extends FeatureMetadata> metadata,
                             Iterable<? extends VariantContribution> contributions) {
        Map<Class<?>, FeatureMetadata<?>> metadataByType = indexMetadata(metadata);
        Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature =
                groupContributions(metadataByType, contributions);
        // Admission is decided here, while the catalog is assembled, not on the merge path:
        // the claims are fully known from the metadata and the contributions alone, and a
        // conflict discovered later would reach the operator as a dispatch anomaly instead
        // of a refusal. Any problem is absorbing -- no catalog, so no proxy, is produced.
        VariantAdmission.admit(metadataByType, contributionsByFeature);
        // Reported after the merge is decidable and before any proxy exists: a declared
        // value no module implements is a fact of the assembled classpath, so an operator
        // can learn it at startup rather than from the first dispatch that selects it.
        VariantCompletenessReport.report(metadataByType.values(),
                candidate -> implementedValues(candidate,
                        contributionsByFeature.getOrDefault(candidate.featureType(), List.of())));
        return new FeatureCatalog(metadataByType, contributionsByFeature);
    }

    /**
     * Returns the merged variant suppliers for the given feature: the ones its own
     * module baked in, plus the ones other modules contributed.
     *
     * <p>Composed on call rather than at {@link #load()}, because a feature's own
     * {@code variantSuppliers()} is read when its proxy is first created, not when the
     * catalog is built -- metadata is free to finish populating itself in between, and
     * snapshotting earlier would silently discard whatever it added. Callers invoke this
     * from their proxy cache's miss path, so it runs at most once per feature type and
     * never per dispatch.
     *
     * <p>Returns an empty map for an unknown feature, so a caller never has to
     * distinguish "no variants" from "no such feature" -- {@link #metadataFor} already
     * answers the second question.
     *
     * @param featureType the feature interface
     * @return the merged suppliers by canonical variant value
     */
    public Map<String, Supplier<?>> variantSuppliersFor(Class<?> featureType) {
        FeatureMetadata<?> metadata = metadataByType.get(featureType);
        if (metadata == null) {
            return Map.of();
        }
        return Map.copyOf(mergeVariants(metadata, contributionsByFeature.getOrDefault(featureType, List.of())));
    }

    /**
     * Returns the metadata for the given feature interface, or null when the
     * classpath carries none.
     *
     * @param featureType the feature interface
     * @return the generated metadata, or null
     */
    public FeatureMetadata<?> metadataFor(Class<?> featureType) {
        return metadataByType.get(featureType);
    }

    /**
     * Returns every discovered metadata, in discovery order.
     *
     * @return the discovered metadata
     */
    public Collection<FeatureMetadata<?>> allMetadata() {
        return metadataByType.values();
    }

    /**
     * Returns every discovered feature interface type.
     *
     * @return the discovered feature types
     */
    public Set<Class<?>> featureTypes() {
        return metadataByType.keySet();
    }

    /**
     * Groups every contribution by the feature it serves.
     *
     * <p>A contribution whose target feature has no metadata on this classpath is kept
     * out of the groups and reported here, at startup: nothing would ever look that
     * feature up, so deferring the report would make it a silent loss.
     */
    @SuppressWarnings("rawtypes")
    private static Map<Class<?>, List<VariantContribution<?>>> groupContributions(
            Map<Class<?>, FeatureMetadata<?>> metadataByType,
            Iterable<? extends VariantContribution> contributions) {
        Map<Class<?>, List<VariantContribution<?>>> byFeature = new LinkedHashMap<>();
        for (VariantContribution<?> contribution : contributions) {
            if (!metadataByType.containsKey(contribution.featureType())) {
                warnUnknownTarget(contribution);
                continue;
            }
            byFeature.computeIfAbsent(contribution.featureType(), key -> new ArrayList<>())
                    .add(contribution);
        }
        return byFeature;
    }

    /**
     * The variant values the merged map will serve for a feature: its own keys plus every
     * contributed key. Equal to the merge's key set, because claiming a value only ever adds
     * a key or keeps the incumbent, but computed without the merge's warnings so that a
     * conflict is not reported once here and again when the proxy is created.
     */
    private static Set<String> implementedValues(FeatureMetadata<?> metadata,
                                                 List<VariantContribution<?>> contributions) {
        Set<String> values = new TreeSet<>(metadata.variantSuppliers().keySet());
        contributions.forEach(contribution -> values.addAll(contribution.variantSuppliers().keySet()));
        return values;
    }

    /**
     * Merges one feature's contributions into its own variant map.
     *
     * <p>A union over variant value keyed by CONTRIBUTING CLASS NAME, never last-wins:
     * {@link ServiceLoader} provider order is classpath-dependent and unspecified, so a
     * last-wins rule would make the merged result depend on it. The feature's own map is
     * the first operand rather than being emptied, so a shaded jar that drops the
     * contribution service file degrades to pre-1.2 dispatch instead of losing every
     * variant.
     */
    private static Map<String, Supplier<?>> mergeVariants(FeatureMetadata<?> metadata,
                                                          List<VariantContribution<?>> contributions) {
        Map<String, Supplier<?>> suppliers = new LinkedHashMap<>(metadata.variantSuppliers());
        if (contributions.isEmpty()) {
            return suppliers;
        }
        Map<String, String> names = new LinkedHashMap<>(metadata.variantClassNames());
        for (VariantContribution<?> contribution : contributions) {
            contribution.variantSuppliers().forEach((variantValue, supplier) ->
                    claimVariant(contribution, variantValue, supplier, suppliers, names));
        }
        return suppliers;
    }

    /**
     * Records one contributed (variant value, supplier) claim, or reports why it is not
     * taken. Kept loud rather than silent: a dropped contribution means a variant the
     * developer wrote never dispatches, which is invisible from the call site.
     */
    private static void claimVariant(VariantContribution<?> contribution, String variantValue,
                                     Supplier<?> supplier, Map<String, Supplier<?>> suppliers,
                                     Map<String, String> names) {
        String claimant = contribution.contributingClassName();
        if (!suppliers.containsKey(variantValue)) {
            suppliers.put(variantValue, supplier);
            names.put(variantValue, claimant);
            return;
        }

        String incumbent = names.get(variantValue);
        if (incumbent == null) {
            // Metadata generated before FlagZen 1.2.0 names none of its variants, so
            // admission could not compare this claim against it and the conflict reaches
            // here instead. Kept loud, and the incumbent kept, because replacing a
            // feature's own baked variant on a guess would change dispatch silently.
            warnUnnamedIncumbent(contribution, variantValue);
        }
        // Otherwise the incumbent is this same class reaching the catalog by both routes --
        // its metadata entry and its own contribution, which is every same-module variant.
        // A competing named claim cannot reach this point: admission refused it when the
        // catalog was built.
    }

    private static void warnUnknownTarget(VariantContribution<?> contribution) {
        LOGGER.log(System.Logger.Level.WARNING, () -> """
                WHAT: variant %s contributes to feature %s, which has no FeatureMetadata \
                on this classpath, so the contribution is not merged.
                WHY: without the feature's generated metadata there is no variant map to \
                merge into and no flag key to dispatch on.
                HOW: put the module owning %s on the runtime classpath, compiled with the \
                FlagZen annotation processor."""
                .formatted(contribution.contributingClassName(),
                        contribution.featureType().getName(),
                        contribution.featureType().getName()));
    }

    private static void warnUnnamedIncumbent(VariantContribution<?> contribution, String variantValue) {
        LOGGER.log(System.Logger.Level.WARNING, () -> """
                WHAT: variant value '%s' of feature %s is already served by metadata that \
                does not name its variant class, so the contribution from %s is not merged.
                WHY: with no incumbent class name the two claims cannot be compared, and \
                replacing the feature's own baked variant on a guess would change dispatch \
                silently.
                HOW: recompile the module owning %s with FlagZen 1.2.0 or later, or remove \
                the duplicate claim on '%s'."""
                .formatted(variantValue, contribution.featureType().getName(),
                        contribution.contributingClassName(),
                        contribution.featureType().getName(), variantValue));
    }

    @SuppressWarnings("rawtypes")
    private static Map<Class<?>, FeatureMetadata<?>> indexMetadata(Iterable<? extends FeatureMetadata> discovered) {
        Map<Class<?>, FeatureMetadata<?>> map = new LinkedHashMap<>();
        Map<Class<?>, Set<String>> claimants = new LinkedHashMap<>();
        for (FeatureMetadata<?> metadata : discovered) {
            map.putIfAbsent(metadata.featureType(), metadata);
            claimants.computeIfAbsent(metadata.featureType(), key -> new TreeSet<>())
                    .add(metadata.getClass().getName());
        }
        claimants.forEach((featureType, classNames) -> {
            if (classNames.size() > 1) {
                throw duplicateMetadata(featureType, classNames);
            }
        });
        return map;
    }

    /**
     * Two metadata classes for one feature used to resolve by classpath order, so the
     * proxy an application got depended on how its jars happened to be listed.
     */
    private static FlagZenException duplicateMetadata(Class<?> featureType, Set<String> classNames) {
        return new FlagZenException("""
                WHAT: feature %s is described by more than one FeatureMetadata: %s.
                WHY: only one can define its flag key, fallback and variants, and picking one \
                by classpath order would make dispatch differ between environments.
                HOW: keep exactly one module that compiles %s with the FlagZen annotation \
                processor on the runtime classpath."""
                .formatted(featureType.getName(), String.join(", ", classNames), featureType.getName()));
    }
}
