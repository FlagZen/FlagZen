package com.flagzen.internal;

import com.flagzen.FeatureType;
import com.flagzen.FlagZenException;
import com.flagzen.spi.DefaultVariantContribution;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.VariantContribution;
import com.flagzen.spi.VariantKey;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Function;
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

    /**
     * The lowest {@link FeatureMetadata#metadataVersion()} whose metadata implements the
     * members every cross-module check reads. Version 3 adds six members; these checks read
     * four of them: {@code declaredVariantValues}, {@code valueType}, {@code orderedDispatch}
     * and {@code crossModuleDeclared}.
     *
     * <p>Deliberately NOT the dispatcher's hook-aware threshold. That one answers whether a
     * proxy can emit events; this one answers whether a contribution may enter the merge at
     * all. Collapsing them would couple hook observability to cross-module admission.
     */
    private static final int CHECKED_METADATA_VERSION = 3;

    private final Map<Class<?>, FeatureMetadata<?>> metadataByType;
    private final Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature;
    private final Map<Class<?>, List<DefaultVariantContribution<?>>> defaultsByFeature;

    private FeatureCatalog(Map<Class<?>, FeatureMetadata<?>> metadataByType,
                           Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature,
                           Map<Class<?>, List<DefaultVariantContribution<?>>> defaultsByFeature) {
        this.metadataByType = metadataByType;
        this.contributionsByFeature = contributionsByFeature;
        this.defaultsByFeature = defaultsByFeature;
    }

    /**
     * Builds the catalog from every {@link FeatureMetadata}, {@link VariantContribution} and
     * {@link DefaultVariantContribution} provider visible to the current thread's context
     * class loader.
     *
     * <p>All three service loads run once here, at startup. Nothing in this class runs per
     * dispatch.
     *
     * @return the catalog of discovered features
     * @throws FlagZenException if two differently named metadata classes describe one
     *         feature, or if contributions cannot be admitted: a contribution a
     *         condition-ordered feature can never evaluate, a contributed key that is not the
     *         canonical form of the feature's value type, two classes claiming one variant
     *         value, a contributed value the feature's Variant enum does not declare, or more
     *         than one class claiming a feature's default
     */
    public static FeatureCatalog load() {
        return of(ServiceLoader.load(FeatureMetadata.class),
                ServiceLoader.load(VariantContribution.class),
                ServiceLoader.load(DefaultVariantContribution.class));
    }

    /**
     * Builds the catalog from already-discovered metadata and variant contributions,
     * with no contributed default.
     */
    @SuppressWarnings("rawtypes")
    static FeatureCatalog of(Iterable<? extends FeatureMetadata> metadata,
                             Iterable<? extends VariantContribution> contributions) {
        return of(metadata, contributions, List.of());
    }

    /**
     * Builds the catalog from already-discovered providers, refusing them exactly as
     * {@link #load()} does. {@link #load()} is the only production caller; tests use it to
     * exercise discovery, admission and the merge without a classpath.
     */
    @SuppressWarnings("rawtypes")
    static FeatureCatalog of(Iterable<? extends FeatureMetadata> metadata,
                             Iterable<? extends VariantContribution> contributions,
                             Iterable<? extends DefaultVariantContribution> defaults) {
        Map<Class<?>, FeatureMetadata<?>> metadataByType = indexMetadata(metadata);
        Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature =
                groupContributions(metadataByType, contributions);
        Map<Class<?>, List<DefaultVariantContribution<?>>> defaultsByFeature =
                groupDefaults(metadataByType, defaults);
        // Decided FIRST, before every value-level judgement: a target that cannot report its
        // declared values, its value type or its ordered-ness is a problem about the (contribution,
        // target) pair itself, and every later check would otherwise read an empty answer off that
        // metadata and conclude nothing is wrong.
        refuseStaleTargets(metadataByType, contributionsByFeature);
        // Decided before admission, because an unevaluable contribution is wrong whatever
        // value it claims: a refusal about the claimed value would send the operator after
        // a declaration that is not the problem.
        refuseUnevaluableContributions(metadataByType, contributionsByFeature);
        // Decided before admission for the same reason: a key the feature's declared type
        // cannot hold is wrong whatever value it was meant to claim, and judging it against
        // the declared values first would name a declaration that is not the problem.
        refuseNonCanonicalKeys(metadataByType, contributionsByFeature);
        // Admission is decided here, while the catalog is assembled, not on the merge path:
        // the claims are fully known from the metadata and the contributions alone, and a
        // conflict discovered later would reach the operator as a dispatch anomaly instead
        // of a refusal. Any problem is absorbing -- no catalog, so no proxy, is produced.
        VariantAdmission.admit(metadataByType, contributionsByFeature, defaultsByFeature);
        // Reported after the merge is decidable and before any proxy exists: a declared
        // value no module implements is a fact of the assembled classpath, so an operator
        // can learn it at startup rather than from the first dispatch that selects it.
        VariantCompletenessReport.report(metadataByType.values(),
                candidate -> implementedValues(candidate,
                        contributionsByFeature.getOrDefault(candidate.featureType(), List.of())),
                candidate -> !defaultsByFeature.getOrDefault(candidate.featureType(), List.of()).isEmpty());
        return new FeatureCatalog(metadataByType, contributionsByFeature, defaultsByFeature);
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
     * Returns the merged default supplier for the given feature: its own baked default, or
     * the one another module contributed, or null when nothing claims the slot.
     *
     * <p>WHICH default is disputed was already decided when the catalog was built, so a
     * classpath with two claimants never reaches this method. Only the supplier itself is
     * read here, for the same reason {@link #variantSuppliersFor} composes on call:
     * {@code defaultVariantSupplier()} is read when a feature's proxy is first created, not
     * when the catalog is built, and metadata is free to finish populating itself in
     * between. Callers invoke this from their proxy cache's miss path, so it runs at most
     * once per feature type and never per dispatch.
     *
     * <p>The feature's OWN supplier wins when it has one. For a feature holding its own
     * {@code @DefaultVariant}, its baked supplier and the contributed one are
     * {@code X::new} on the same class -- admission proved the names equal -- so preferring
     * the incumbent keeps construction byte-identical to v1.1.x.
     *
     * <p>A null answer is exactly what {@code defaultVariantSupplier()} returned for a
     * feature with no default, which is what makes the declared fallback strategy -- an
     * {@code UnmatchedVariantException} under REQUIRED -- still apply.
     *
     * @param featureType the feature interface
     * @return the merged default supplier, or null when nothing claims the slot
     */
    public Supplier<?> defaultVariantSupplierFor(Class<?> featureType) {
        FeatureMetadata<?> metadata = metadataByType.get(featureType);
        if (metadata == null) {
            return null;
        }
        Supplier<?> own = metadata.defaultVariantSupplier();
        if (own != null) {
            if (metadata.defaultVariantClassName() == null) {
                // Metadata generated before FlagZen 2.0.0 names no default class, so
                // admission could not compare a contributed default against it. The
                // incumbent is kept, as for variants, and the contribution reported.
                defaultsByFeature.getOrDefault(featureType, List.of())
                        .forEach(FeatureCatalog::warnUnnamedDefaultIncumbent);
            }
            return own;
        }
        return defaultsByFeature.getOrDefault(featureType, List.of()).stream()
                .findFirst()
                .map(DefaultVariantContribution::supplier)
                .orElse(null);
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
     * Groups every contributed default by the feature it serves, reusing the unknown-target
     * rule the variant contributions already follow: a default whose target feature has no
     * metadata on this classpath is kept out of the groups and reported here, because
     * nothing would ever look that feature up and deferring would make it a silent loss.
     */
    @SuppressWarnings("rawtypes")
    private static Map<Class<?>, List<DefaultVariantContribution<?>>> groupDefaults(
            Map<Class<?>, FeatureMetadata<?>> metadataByType,
            Iterable<? extends DefaultVariantContribution> defaults) {
        Map<Class<?>, List<DefaultVariantContribution<?>>> byFeature = new LinkedHashMap<>();
        for (DefaultVariantContribution<?> contribution : defaults) {
            if (!metadataByType.containsKey(contribution.featureType())) {
                warnUnknownDefaultTarget(contribution);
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
     * contribution service file degrades to pre-2.0 dispatch instead of losing every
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
            // Metadata that claims the checked version without naming its variants --
            // hand-written metadata, which the version check cannot see through -- gives
            // admission nothing to compare this claim against, so the conflict reaches here.
            // Older generated metadata never does: its contributions are refused earlier.
            // Kept loud, and the incumbent kept, because replacing a feature's own baked
            // variant on a guess would change dispatch silently.
            warnUnnamedIncumbent(contribution, variantValue);
        }
        // Otherwise the incumbent is this same class reaching the catalog by both routes --
        // its metadata entry and its own contribution, which is every same-module variant.
        // A competing named claim cannot reach this point: admission refused it when the
        // catalog was built.
    }

    /**
     * Refuses, in one message, every contribution on this classpath whose target feature's
     * metadata was generated before the cross-module checks existed.
     *
     * <p>Keyed on {@link FeatureMetadata#metadataVersion()}, which ADR-025 defines as the
     * SPI's own contract marker, and this decides a PROPERTY rather than a name: metadata
     * reporting below {@value #CHECKED_METADATA_VERSION} genuinely does not implement
     * {@code declaredVariantValues}, {@code valueType}, {@code orderedDispatch} or
     * {@code crossModuleDeclared} -- which are exactly the four facts every cross-module
     * check reads. Admitting such a contribution would run none of them: its value would
     * never be matched against the feature's declared values, its key never against the
     * declared value type, and on a condition-ordered target -- whose own proxy is baked and
     * never reads the merged map -- it would be dropped from dispatch without a word.
     *
     * <p>Evaluated per CONTRIBUTION, never per metadata. A feature compiled by an older
     * FlagZen that nothing contributes to is exactly as serviceable as it was in v1.1.x: no
     * contribution, so this rule is never reached.
     *
     * <p>Honest limit, carried rather than closed: hand-written metadata mints its own
     * version number, so one claiming {@value #CHECKED_METADATA_VERSION} without
     * implementing the version-3 members is ADMITTED here, and every downstream check then
     * reads an empty answer off it. The SPI cannot exclude that state; the risk owner is the
     * author of the hand-written metadata.
     *
     * <p>Distinct from the hook-staleness warning in {@code DefaultFeatureDispatcher}, which
     * answers a different question (can this proxy emit events), at a different time (first
     * proxy creation) and with a different severity. The two thresholds stay separate so
     * hook observability is never coupled to cross-module admission.
     */
    private static void refuseStaleTargets(
            Map<Class<?>, FeatureMetadata<?>> metadataByType,
            Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature) {
        List<String> entries = new ArrayList<>();
        contributionsByFeature.forEach((featureType, forFeature) -> {
            FeatureMetadata<?> metadata = metadataByType.get(featureType);
            if (metadata.metadataVersion() >= CHECKED_METADATA_VERSION) {
                return;
            }
            forFeature.stream()
                    .map(contribution -> staleTargetEntry(metadata, contribution))
                    .forEach(entries::add);
        });
        // EVERY stale-target problem is collected in one pass and reported together: an
        // operator finishing a half-done upgrade has one independently actionable item per
        // stale module, and stopping at the first would cost them a restart each.
        refuseSorted(entries, FeatureCatalog::staleTargets);
    }

    /**
     * Throws one refusal for the given entry lines, sorted, or returns when there are none.
     * Each line begins with the feature type name and continues with the contributing
     * class, so one sort makes the message a function of WHAT is wrong -- byte-identical
     * whatever order ServiceLoader read the providers in. Every refusal rule goes through
     * here so none can skip the sort.
     */
    private static void refuseSorted(List<String> entries, Function<List<String>, FlagZenException> refusal) {
        if (entries.isEmpty()) {
            return;
        }
        List<String> sorted = new ArrayList<>(entries);
        sorted.sort(Comparator.naturalOrder());
        throw refusal.apply(sorted);
    }

    /**
     * A contribution's keys for a refusal line, sorted, a null key included as "null" rather
     * than crashing the sort. A contribution with no keys is a condition-only variant.
     */
    private static String renderedKeys(VariantContribution<?> contribution) {
        List<String> keys = contribution.variantSuppliers().keySet().stream()
                .sorted(Comparator.nullsFirst(Comparator.naturalOrder()))
                .map(String::valueOf)
                .toList();
        return keys.isEmpty() ? "(none, condition only)" : String.join(", ", keys);
    }

    /** Renders one refused pair as a single line beginning with the feature type name. */
    private static String staleTargetEntry(FeatureMetadata<?> metadata, VariantContribution<?> contribution) {
        String values = renderedKeys(contribution);
        return "%s (flag '%s') <- %s, value(s) %s: the target's metadata reports version %d, below version %d"
                .formatted(metadata.featureType().getName(), metadata.flagKey(),
                        contribution.contributingClassName(), values,
                        metadata.metadataVersion(), CHECKED_METADATA_VERSION);
    }

    /**
     * One refusal for every contribution aimed at a stale target, numbered, so an operator
     * finishes the whole upgrade before restarting rather than one module per restart.
     */
    private static FlagZenException staleTargets(List<String> entries) {
        String numbered = numbered(entries);
        return new FlagZenException("""
                WHAT: %d variant(s) contributed from another module target a feature whose own \
                module was compiled by an older FlagZen:
                %s\
                WHY: such a target can report neither its declared variant values nor its \
                value type, nor whether it dispatches by condition order -- and those are \
                exactly the facts the cross-module checks read. Merging the contribution would \
                therefore accept it with none of the cross-module checks run: its value would \
                never be matched against the feature's declared values and its key never \
                against the declared value type. On a condition-ordered feature the \
                contribution would be silently ignored, because that feature's own proxy is \
                baked when its module is compiled and never reads the merged variant map.
                HOW: recompile the module owning each feature listed above with FlagZen 2.0.0 \
                or later, so its metadata can state those facts; or remove the contribution \
                from the module that cannot be checked against it."""
                .formatted(entries.size(), numbered));
    }

    /**
     * Refuses, in one message, every contribution on this classpath that the feature it
     * targets could never evaluate.
     *
     * <p>A contribution is unevaluable when its target feature was NOT compiled alongside
     * it and either side carries a predicate: the target dispatches by condition or order,
     * so its proxy is baked and never reads the merged map, or the contribution itself
     * declares an order or condition the (value -&gt; supplier) carrier cannot hold.
     *
     * <p>A contribution whose target WAS visible at compile time is left alone even for an
     * ordered feature. It is the feature's own variant announcing itself a second time, is
     * already baked into that feature's proxy, and dispatch for it stays byte-identical to
     * v1.1.x. Refusing it would stop startup for every ordered feature that exists today.
     */
    private static void refuseUnevaluableContributions(
            Map<Class<?>, FeatureMetadata<?>> metadataByType,
            Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature) {
        List<String> entries = new ArrayList<>();
        contributionsByFeature.forEach((featureType, forFeature) -> {
            FeatureMetadata<?> metadata = metadataByType.get(featureType);
            forFeature.stream()
                    .filter(contribution -> isUnevaluable(metadata, contribution))
                    .map(contribution -> unevaluableEntry(metadata, contribution))
                    .forEach(entries::add);
        });
        refuseSorted(entries, FeatureCatalog::unevaluableContributions);
    }

    /**
     * Refuses, in one message, every contributed key on this classpath that is not the
     * canonical form of a value of the target feature's declared type.
     *
     * <p>Runs before the merged map ever leaves this catalog, because the parse into the
     * declared type happens LATER -- inside the feature's own generated proxy factory --
     * where nothing knows which module supplied the key. Admitting a non-canonical key
     * therefore has three failure modes and no good one: {@code Integer.parseInt} throws a
     * {@link NumberFormatException} naming only the string, {@code Boolean.parseBoolean}
     * throws nothing and binds the variant to {@code false}, and two spellings of one value
     * collapse to a single typed entry chosen by insertion order.
     *
     * <p>One rule closes all three, because it restores injectivity of the parse: a key is
     * admitted when the canonical string form of the value it denotes equals the key
     * itself. The merge's order-independence then survives the conversion instead of being
     * guarded symptom by symptom.
     *
     * <p>A feature whose metadata reports no declared type is SKIPPED, not warned: that is
     * every metadata generated before FlagZen 2.0.0 and every hand-written one, and
     * "unknown type" is not "string type". Their keys pass through exactly as they did.
     */
    private static void refuseNonCanonicalKeys(
            Map<Class<?>, FeatureMetadata<?>> metadataByType,
            Map<Class<?>, List<VariantContribution<?>>> contributionsByFeature) {
        List<String> entries = new ArrayList<>();
        contributionsByFeature.forEach((featureType, forFeature) -> {
            FeatureMetadata<?> metadata = metadataByType.get(featureType);
            metadata.valueType().ifPresent(declaredType ->
                    forFeature.forEach(contribution ->
                            collectNonCanonicalKeys(metadata, declaredType, contribution, entries)));
        });
        refuseSorted(entries, FeatureCatalog::nonCanonicalKeys);
    }

    private static void collectNonCanonicalKeys(FeatureMetadata<?> metadata, FeatureType declaredType,
                                                VariantContribution<?> contribution, List<String> entries) {
        // A null key cannot be sorted by a TreeSet; it is still a non-canonical key to
        // refuse, so it is ordered first rather than allowed to crash the catalog build.
        contribution.variantSuppliers().keySet().stream()
                .sorted(Comparator.nullsFirst(Comparator.naturalOrder()))
                .filter(key -> !CanonicalVariantKey.isCanonical(declaredType, key))
                .map(key -> nonCanonicalEntry(metadata, declaredType, contribution, key))
                .forEach(entries::add);
    }

    /**
     * Renders one offending key as a single line beginning with the feature type name.
     *
     * <p>Two shapes, because the two cases have opposite fixes. A key that DENOTES a value
     * of the declared type but spells it differently is reported beside that value's
     * canonical form: the contribution is right about which value it serves and wrong only
     * about how it writes it. A key that denotes no value of the type at all is reported
     * beside the type, which is the population it was judged against -- the operator then
     * sees a module compiled against an edition where the flag had another type.
     */
    private static String nonCanonicalEntry(FeatureMetadata<?> metadata, FeatureType declaredType,
                                            VariantContribution<?> contribution, String key) {
        String problem = CanonicalVariantKey.canonicalFormOf(declaredType, key)
                .map(canonical -> "key '%s' is not the canonical form of the %s value it denotes; the canonical form is '%s'"
                        .formatted(key, declaredType, canonical))
                .orElseGet(() -> "key '%s' is not a value of the declared value type %s at all"
                        .formatted(key, declaredType));
        return "%s (flag '%s') <- %s: %s".formatted(
                metadata.featureType().getName(), metadata.flagKey(),
                contribution.contributingClassName(), problem);
    }

    /**
     * One refusal for every non-canonical key this classpath carries, numbered, so an
     * operator fixes all of them before restarting rather than one per restart.
     */
    private static FlagZenException nonCanonicalKeys(List<String> entries) {
        String numbered = numbered(entries);
        return new FlagZenException("""
                WHAT: %d variant key(s) contributed from another module are not the canonical \
                form of a value of the feature's declared value type:
                %s\
                WHY: a contributed variant travels as a STRING key and is parsed into the \
                feature's declared type inside that feature's own generated proxy factory, \
                where nothing knows which module supplied it. A non-canonical key either \
                fails that parse as an unexplained NumberFormatException, or -- for a \
                boolean -- parses silently to false and binds the variant to a value nobody \
                wrote, or denotes the same value as another key and lets classpath order \
                decide which class serves it.
                HOW: contribute the canonical form of the value for the feature's declared \
                type, which com.flagzen.spi.VariantKey derives: use the typed @Variant \
                attribute matching the feature's declared type and recompile the \
                contributing module against the current edition of the feature, or, for a \
                hand-written VariantContribution, build the key with VariantKey."""
                .formatted(entries.size(), numbered));
    }

    private static boolean isUnevaluable(FeatureMetadata<?> metadata, VariantContribution<?> contribution) {
        if (contribution.featureVisibleAtCompileTime()) {
            return false;
        }
        return metadata.orderedDispatch() || contribution.declaresConditionOrOrder();
    }

    /**
     * Renders one offending pair as a single line beginning with the feature type name, so
     * the line is both the sort key and what the operator reads.
     */
    private static String unevaluableEntry(FeatureMetadata<?> metadata, VariantContribution<?> contribution) {
        String values = renderedKeys(contribution);
        String limitation = metadata.orderedDispatch()
                ? "that feature chooses between its variants by condition or order"
                : "the contributing variant declares its own dispatch order or condition";
        return "%s (flag '%s') <- %s, value(s) %s: %s".formatted(
                metadata.featureType().getName(), metadata.flagKey(),
                contribution.contributingClassName(), values, limitation);
    }

    /**
     * One refusal for every unevaluable contribution this classpath carries, numbered, so
     * an operator fixes all of them before restarting rather than one per restart.
     */
    /** Renders refusal entries as an indented, 1-based numbered list, one per line. */
    private static String numbered(List<String> entries) {
        StringBuilder numbered = new StringBuilder();
        for (int index = 0; index < entries.size(); index++) {
            numbered.append("  ").append(index + 1).append(". ").append(entries.get(index)).append('\n');
        }
        return numbered.toString();
    }

    private static FlagZenException unevaluableContributions(List<String> entries) {
        String numbered = numbered(entries);
        return new FlagZenException("""
                WHAT: %d variant(s) contributed from another module can never be evaluated by \
                the feature they target:
                %s\
                WHY: a feature that dispatches by condition or order fixes its variants AND \
                their predicates when its own module is compiled, and its generated proxy \
                never reads a variant map; a contribution travels as a variant value and a \
                supplier, which can carry neither an order nor a condition. Either way the \
                contributed variant can never be evaluated, so merging it would leave it \
                permanently unreachable in silence.
                HOW: move the contributing class into the module that owns the feature, or \
                remove the order and when attributes so the feature dispatches by variant \
                value alone."""
                .formatted(entries.size(), numbered));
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

    private static void warnUnknownDefaultTarget(DefaultVariantContribution<?> contribution) {
        LOGGER.log(System.Logger.Level.WARNING, () -> """
                WHAT: default variant %s contributes to feature %s, which has no \
                FeatureMetadata on this classpath, so the contributed default is not merged.
                WHY: without the feature's generated metadata there is no default slot to \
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
                HOW: recompile the module owning %s with FlagZen 2.0.0 or later, or remove \
                the duplicate claim on '%s'."""
                .formatted(variantValue, contribution.featureType().getName(),
                        contribution.contributingClassName(),
                        contribution.featureType().getName(), variantValue));
    }

    private static void warnUnnamedDefaultIncumbent(DefaultVariantContribution<?> contribution) {
        LOGGER.log(System.Logger.Level.WARNING, () -> """
                WHAT: feature %s already has a default from metadata that does not name its \
                default class, so the default contributed by %s is not used.
                WHY: with no incumbent class name the two defaults cannot be compared, and \
                replacing the feature's own default on a guess would change dispatch silently.
                HOW: recompile the module owning %s with FlagZen 2.0.0 or later, or remove \
                one of the two defaults."""
                .formatted(contribution.featureType().getName(), contribution.contributingClassName(),
                        contribution.featureType().getName()));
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
        // EVERY such feature is collected and listed, sorted, like every other refusal: the
        // first one in discovery order would name a different feature depending on how the
        // classpath happened to be read, and would cost the operator a restart per feature.
        List<String> entries = new ArrayList<>();
        claimants.forEach((featureType, classNames) -> {
            if (classNames.size() > 1) {
                entries.add(featureType.getName() + ": " + String.join(", ", classNames));
            }
        });
        refuseSorted(entries, FeatureCatalog::duplicateMetadata);
        return map;
    }

    /**
     * Two metadata classes for one feature used to resolve by classpath order, so the
     * proxy an application got depended on how its jars happened to be listed.
     */
    private static FlagZenException duplicateMetadata(List<String> entries) {
        return new FlagZenException("""
                WHAT: %d feature(s) are each described by more than one FeatureMetadata:
                %s\
                WHY: only one can define a feature's flag key, fallback and variants, and picking \
                one by classpath order would make dispatch differ between environments.
                HOW: for each listed feature, keep exactly one module that compiles it with the \
                FlagZen annotation processor on the runtime classpath."""
                .formatted(entries.size(), numbered(entries)));
    }
}
