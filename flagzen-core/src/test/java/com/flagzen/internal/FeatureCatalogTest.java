package com.flagzen.internal;

import com.flagzen.FallbackStrategy;
import com.flagzen.FeatureType;
import com.flagzen.FlagZenException;
import com.flagzen.spi.DefaultVariantContribution;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import com.flagzen.spi.VariantContribution;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for the ADR-031 startup merge: how {@link FeatureCatalog} folds variant
 * contributions from other modules into a feature's own variant map.
 *
 * <p>Drives {@link FeatureCatalog#of} with hand-built metadata and contributions, so
 * each merge rule is observed without a classpath. Warnings are captured through the
 * JUL bridge of the {@code com.flagzen} System.Logger.
 */
class FeatureCatalogTest {

    interface Checkout {
        String execute();
    }

    interface Unpublished {
        String execute();
    }

    private static final Supplier<Checkout> CLASSIC = () -> () -> "classic";
    private static final Supplier<Checkout> STREAMLINED = () -> () -> "streamlined";
    private static final Supplier<Checkout> RIVAL = () -> () -> "rival";

    private final Logger julLogger = Logger.getLogger("com.flagzen");
    private final List<LogRecord> warnings = new ArrayList<>();
    private final Handler capturingHandler = new Handler() {
        @Override
        public void publish(LogRecord record) {
            warnings.add(record);
        }

        @Override
        public void flush() {
        }

        @Override
        public void close() {
        }
    };
    private boolean previousUseParentHandlers;

    @BeforeEach
    void captureJulOutput() {
        previousUseParentHandlers = julLogger.getUseParentHandlers();
        julLogger.setUseParentHandlers(false);
        julLogger.addHandler(capturingHandler);
    }

    @AfterEach
    void releaseJulOutput() {
        julLogger.removeHandler(capturingHandler);
        julLogger.setUseParentHandlers(previousUseParentHandlers);
    }

    @Test
    void contributedVariantJoinsTheFeaturesOwnVariants() {
        var catalog = FeatureCatalog.of(
                List.of(metadata(Map.of("CLASSIC", CLASSIC), Map.of("CLASSIC", "app.Classic"))),
                List.of(contribution("impl.Streamlined", Map.of("STREAMLINED", STREAMLINED))));

        Map<String, Supplier<?>> merged = catalog.variantSuppliersFor(Checkout.class);

        assertThat(merged).containsOnlyKeys("CLASSIC", "STREAMLINED");
        assertThat(merged.get("STREAMLINED")).isSameAs(STREAMLINED);
        assertThat(warnings).isEmpty();
    }

    @Test
    void sameClassReachingTheCatalogByBothRoutesIsMergedSilently() {
        var catalog = FeatureCatalog.of(
                List.of(metadata(Map.of("CLASSIC", CLASSIC), Map.of("CLASSIC", "app.Classic"))),
                List.of(new StubContribution<>(Checkout.class, "app.Classic", Map.of("CLASSIC", RIVAL), true, false)));

        Map<String, Supplier<?>> merged = catalog.variantSuppliersFor(Checkout.class);

        assertThat(merged.get("CLASSIC")).isSameAs(CLASSIC);
        assertThat(warnings).isEmpty();
    }

    @Test
    void competingClaimsAreRefusedNamingBothSorted() {
        assertThatThrownBy(() -> FeatureCatalog.of(
                List.of(metadata(Map.of("CLASSIC", CLASSIC), Map.of("CLASSIC", "b.Classic"))),
                List.of(contribution("a.Classic", Map.of("CLASSIC", RIVAL)))))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining("'CLASSIC'")
                .hasMessageContaining("a.Classic, b.Classic")
                .hasMessageContaining("remove one of the contributions");
    }

    @Test
    void theRefusalOfCompetingClaimsIsTheSameWhateverTheDiscoveryOrder() {
        String declaredOrder = refusalOf(List.of(contribution("b.Classic", Map.of("CLASSIC", CLASSIC)),
                contribution("a.Classic", Map.of("CLASSIC", RIVAL))));
        String reversedOrder = refusalOf(List.of(contribution("a.Classic", Map.of("CLASSIC", RIVAL)),
                contribution("b.Classic", Map.of("CLASSIC", CLASSIC))));

        assertThat(reversedOrder).isEqualTo(declaredOrder);
    }

    @Test
    void aContributedValueTheFeatureDoesNotDeclareIsRefusedNamingTheDeclaredValuesInOrder() {
        assertThatThrownBy(() -> FeatureCatalog.of(
                List.of(declaringMetadata(List.of("CLASSIC", "STREAMLINED"))),
                List.of(contribution("impl.Legacy", Map.of("LEGACY", RIVAL)))))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining("'LEGACY'")
                .hasMessageContaining("impl.Legacy")
                .hasMessageContaining("CLASSIC, STREAMLINED")
                .hasMessageContaining("add the value to the Variant enum");
    }

    @Test
    void metadataThatReportsNoDeclaredValuesConstrainsNothing() {
        // "Not reported" -- metadata generated before FlagZen 2.0.0 -- and "declares an
        // empty Variant enum" both admit any contributed value, matching the compile-time
        // rule, which runs the enum check only for an enum with constants.
        var unreported = FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())),
                List.of(contribution("impl.Legacy", Map.of("LEGACY", RIVAL))));

        assertThat(unreported.variantSuppliersFor(Checkout.class)).containsOnlyKeys("LEGACY");
    }

    @Test
    void metadataThatDeclaresAnEmptyVariantEnumConstrainsNothing() {
        // See the note above: an empty Variant enum admits any contributed value too.
        var declaresNone = FeatureCatalog.of(List.of(declaringMetadata(List.of())),
                List.of(contribution("impl.Legacy", Map.of("LEGACY", RIVAL))));

        assertThat(declaresNone.variantSuppliersFor(Checkout.class)).containsOnlyKeys("LEGACY");
    }

    @Test
    void oneRefusalReportsEveryAdmissionProblemOrderedByVariantValue() {
        assertThatThrownBy(() -> FeatureCatalog.of(
                List.of(declaringMetadata(List.of("CLASSIC", "STREAMLINED"))),
                List.of(contribution("a.Streamlined", Map.of("STREAMLINED", STREAMLINED)),
                        contribution("b.Streamlined", Map.of("STREAMLINED", RIVAL)),
                        contribution("impl.Legacy", Map.of("LEGACY", RIVAL)))))
                .isInstanceOf(FlagZenException.class)
                .satisfies(refusal -> assertThat(refusal.getSuppressed()).isEmpty())
                .satisfies(refusal -> assertThat(refusal.getMessage().indexOf("1) "))
                        .isLessThan(refusal.getMessage().indexOf("2) ")))
                .satisfies(refusal -> assertThat(refusal.getMessage().indexOf("'LEGACY'"))
                        .isLessThan(refusal.getMessage().indexOf("'STREAMLINED'")));
    }

    @Test
    void problemsOfSeveralFeaturesAreOrderedByFeatureTypeWhateverTheDiscoveryOrder() {
        // Variant values order these two problems the opposite way from the feature type
        // names, so only the feature-type dimension of the ordering can put ZED first.
        List<VariantContribution<?>> contributions = List.of(
                new StubContribution<>(Unpublished.class, "a.Alpha", Map.of("ALPHA", () -> () -> "a")),
                new StubContribution<>(Unpublished.class, "b.Alpha", Map.of("ALPHA", () -> () -> "b")),
                contribution("a.Zed", Map.of("ZED", CLASSIC)),
                contribution("b.Zed", Map.of("ZED", RIVAL)));
        FeatureMetadata<?> checkout = metadata(Map.of(), Map.of());
        FeatureMetadata<?> unpublished = new StubMetadata<>(Unpublished.class);

        String checkoutFirst = refusalOf(List.of(checkout, unpublished), contributions);
        String unpublishedFirst = refusalOf(List.of(unpublished, checkout), contributions);

        assertThat(unpublishedFirst).isEqualTo(checkoutFirst);
        assertThat(checkoutFirst.indexOf("'ZED'")).isLessThan(checkoutFirst.indexOf("'ALPHA'"));
    }

    @Test
    void declaredValuesNoModuleImplementsAreReportedOnceInDeclarationOrder() {
        FeatureCatalog.of(List.of(declaringMetadata(List.of("PREMIUM", "CLASSIC", "STREAMLINED"))),
                List.of(contribution("impl.Streamlined", Map.of("STREAMLINED", STREAMLINED))));

        assertThat(warnings).singleElement().satisfies(warning -> {
            assertThat(warning.getLevel()).isEqualTo(Level.WARNING);
            assertThat(warning.getMessage()).contains(
                    "flag 'checkout'", Checkout.class.getName(),
                    "variant value(s) PREMIUM, CLASSIC,", "implemented: STREAMLINED.");
        });
    }

    @Test
    void everyCatalogBuildReportsAgainRatherThanOncePerProcess() {
        FeatureCatalog.of(List.of(declaringMetadata(List.of("CLASSIC"))), List.of());
        FeatureCatalog.of(List.of(declaringMetadata(List.of("CLASSIC"))), List.of());

        assertThat(warnings).hasSize(2);
        assertThat(warnings.get(1).getMessage()).isEqualTo(warnings.get(0).getMessage());
    }

    @Test
    void aFeatureWithNothingImplementedIsReportedAsImplementingNone() {
        FeatureCatalog.of(List.of(declaringMetadata(List.of("CLASSIC"))), List.of());

        assertThat(warnings).singleElement()
                .satisfies(warning -> assertThat(warning.getMessage()).contains("implemented: (none)."));
    }

    @Test
    void aFeatureThatContributionsCompleteIsNotReported() {
        FeatureCatalog.of(List.of(declaringMetadata(List.of("CLASSIC", "STREAMLINED"))),
                List.of(contribution("impl.Classic", Map.of("CLASSIC", CLASSIC)),
                        contribution("impl.Streamlined", Map.of("STREAMLINED", STREAMLINED))));

        assertThat(warnings).isEmpty();
    }

    @Test
    void aFeatureWithADefaultVariantIsNotReported() {
        FeatureCatalog.of(List.of(new DefaultingCheckoutMetadata(declaringMetadata(List.of("CLASSIC")))), List.of());

        assertThat(warnings).isEmpty();
    }

    @Test
    void metadataReportingNoDeclaredValuesIsNotReported() {
        FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())), List.of());

        assertThat(warnings).isEmpty();
    }

    @Test
    void metadataDeclaringAnEmptyVariantEnumIsNotReported() {
        FeatureCatalog.of(List.of(declaringMetadata(List.of())), List.of());

        assertThat(warnings).isEmpty();
    }

    @Test
    void aContributionCompiledWithoutItsOrderedFeatureIsRefusedNamingTheLimitation() {
        assertThatThrownBy(() -> FeatureCatalog.of(List.of(new OrderedCheckoutMetadata(metadata(Map.of(), Map.of()))),
                List.of(new StubContribution<>(Checkout.class, "impl.Streamlined",
                        Map.of("STREAMLINED", STREAMLINED), false, false))))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining(Checkout.class.getName() + " (flag 'checkout') <- impl.Streamlined, value(s) STREAMLINED")
                .hasMessageContaining("that feature chooses between its variants by condition or order");
    }

    @Test
    void anOrderedFeaturesOwnVariantAnnouncingItselfIsAdmitted() {
        var catalog = FeatureCatalog.of(List.of(new OrderedCheckoutMetadata(metadata(Map.of(), Map.of()))),
                List.of(new StubContribution<>(Checkout.class, "app.Classic",
                        Map.of("CLASSIC", CLASSIC), true, true)));

        assertThat(catalog.variantSuppliersFor(Checkout.class).get("CLASSIC")).isSameAs(CLASSIC);
    }

    @Test
    void aConditionOnlyVariantFromAnotherModuleIsRefusedRatherThanIgnored() {
        assertThatThrownBy(() -> FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())),
                List.of(new StubContribution<>(Checkout.class, "impl.Conditioned", Map.of(), false, true))))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining("<- impl.Conditioned, value(s) (none, condition only)")
                .hasMessageContaining("the contributing variant declares its own dispatch order or condition");
    }

    @Test
    void aContributedVariantDeclaringItsOwnOrderIsRefusedEvenForAValueFeature() {
        assertThatThrownBy(() -> FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())),
                List.of(new StubContribution<>(Checkout.class, "impl.Premium",
                        Map.of("PREMIUM", RIVAL), false, true))))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining("impl.Premium, value(s) PREMIUM")
                .hasMessageContaining("the contributing variant declares its own dispatch order or condition");
    }

    @Test
    void aPlainContributionFromAnotherModuleToAValueFeatureIsAdmitted() {
        var catalog = FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())),
                List.of(new StubContribution<>(Checkout.class, "impl.Streamlined",
                        Map.of("STREAMLINED", STREAMLINED), false, false)));

        assertThat(catalog.variantSuppliersFor(Checkout.class)).containsOnlyKeys("STREAMLINED");
    }

    @Test
    void everyUnevaluableContributionIsListedOnceSortedWhateverTheDiscoveryOrder() {
        FeatureMetadata<?> ordered = new OrderedCheckoutMetadata(metadata(Map.of(), Map.of()));
        VariantContribution<?> zed = new StubContribution<>(Checkout.class, "impl.Zed", Map.of("ZED", RIVAL), false, false);
        VariantContribution<?> alpha = new StubContribution<>(Checkout.class, "impl.Alpha", Map.of("ALPHA", CLASSIC), false, false);

        String zedFirst = refusalOf(List.of(ordered), List.of(zed, alpha));
        String alphaFirst = refusalOf(List.of(ordered), List.of(alpha, zed));

        assertThat(zedFirst).isEqualTo(alphaFirst).contains("2 variant(s)");
        assertThat(zedFirst.indexOf("1. " + Checkout.class.getName() + " (flag 'checkout') <- impl.Alpha"))
                .isNotNegative()
                .isLessThan(zedFirst.indexOf("2. " + Checkout.class.getName() + " (flag 'checkout') <- impl.Zed"));
    }

    @Test
    void aContributedKeyThatIsNotTheCanonicalFormOfTheValueTypeIsRefused() {
        FeatureMetadata<?> intFeature = new IntCheckoutMetadata(metadata(Map.of(), Map.of()));

        String refusal = refusalOf(List.of(intFeature), List.of(
                contribution("impl.Padded", Map.of("01", CLASSIC)),
                contribution("impl.Named", Map.of("PREMIUM", RIVAL))));

        assertThat(refusal)
                .contains("<- impl.Padded: key '01' is not the canonical form of the INT value it denotes; the canonical form is '1'")
                .contains("<- impl.Named: key 'PREMIUM' is not a value of the declared value type INT at all");
        assertThat(refusal.indexOf("1. " + Checkout.class.getName() + " (flag 'checkout') <- impl.Named"))
                .isNotNegative()
                .isLessThan(refusal.indexOf("2. " + Checkout.class.getName() + " (flag 'checkout') <- impl.Padded"));
    }

    @Test
    void aNullContributedKeyIsRefusedRatherThanCrashingTheCatalogBuild() {
        Map<String, Supplier<Checkout>> withNullKey = new java.util.HashMap<>();
        withNullKey.put(null, CLASSIC);
        withNullKey.put("1", RIVAL);

        String refusal = refusalOf(List.of(new IntCheckoutMetadata(metadata(Map.of(), Map.of()))),
                List.of(contribution("impl.Broken", withNullKey)));

        assertThat(refusal).contains("<- impl.Broken: key 'null' is not a value of the declared value type INT at all");
    }

    @Test
    void aNullContributedKeyToAFeatureWithNoValueTypeIsRefusedRatherThanCrashing() {
        Map<String, Supplier<Checkout>> nullKeyed = new java.util.HashMap<>();
        nullKeyed.put(null, CLASSIC);

        assertThatThrownBy(() -> FeatureCatalog.of(List.of(declaringMetadata(List.of("CLASSIC"))),
                List.of(contribution("impl.NullKeyed", nullKeyed))))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining("impl.NullKeyed");
    }

    @Test
    void aCanonicalContributedKeyIsAdmitted() {
        var catalog = FeatureCatalog.of(List.of(new IntCheckoutMetadata(metadata(Map.of(), Map.of()))),
                List.of(contribution("impl.One", Map.of("1", CLASSIC))));

        assertThat(catalog.variantSuppliersFor(Checkout.class)).containsOnlyKeys("1");
    }

    @Test
    void metadataReportingNoValueTypeIsNotJudged() {
        var catalog = FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())),
                List.of(contribution("impl.Padded", Map.of("01", CLASSIC))));

        assertThat(catalog.variantSuppliersFor(Checkout.class)).containsOnlyKeys("01");
    }

    @Test
    void aContributionAgainstMetadataReportingVersionOneIsRefusedAsOneReportingVersionTwoIs() {
        // The rule decides a PROPERTY -- whether the target implements the four members the
        // cross-module checks read -- so every version below the checked one is refused the
        // same way. Both messages are compared, not merely both non-null.
        String one = refusalOf(1);
        String two = refusalOf(2);

        assertThat(one).contains("reports version 1, below version 3");
        assertThat(two).contains("reports version 2, below version 3");
        assertThat(one.replace("version 1,", "version 2,")).isEqualTo(two);
    }

    @Test
    void everyStaleTargetIsListedInOneRefusalSortedWhateverTheDiscoveryOrder() {
        FeatureMetadata<?> checkout = new LegacyMetadata<>(Checkout.class, 2);
        FeatureMetadata<?> unpublished = new LegacyMetadata<>(Unpublished.class, 2);
        VariantContribution<?> zed = new StubContribution<>(Checkout.class, "impl.Zed", Map.of("ZED", RIVAL));
        VariantContribution<?> alpha = new StubContribution<>(Unpublished.class, "impl.Alpha",
                Map.of("ALPHA", () -> () -> "a"));

        String zedFirst = refusalMessageOf(List.of(checkout, unpublished), List.of(zed, alpha));
        String alphaFirst = refusalMessageOf(List.of(unpublished, checkout), List.of(alpha, zed));

        // One refusal accounting for BOTH, byte-identical across the two discovery orders.
        assertThat(zedFirst).isEqualTo(alphaFirst);
        assertThat(zedFirst).contains("2 variant(s)");
        assertThat(zedFirst.indexOf("1. " + Checkout.class.getName()))
                .isPositive()
                .isLessThan(zedFirst.indexOf("2. " + Unpublished.class.getName()));
    }

    @Test
    void aConditionOnlyOrNullKeyedContributionToAStaleTargetIsNamedForWhatItIs() {
        Map<String, Supplier<Checkout>> nullKeyed = new java.util.HashMap<>();
        nullKeyed.put(null, CLASSIC);

        String refusal = refusalMessageOf(List.of(new LegacyMetadata<>(Checkout.class, 2)), List.of(
                new StubContribution<>(Checkout.class, "impl.Conditioned", Map.of(), false, true),
                contribution("impl.NullKeyed", nullKeyed)));

        assertThat(refusal)
                .contains("<- impl.Conditioned, value(s) (none, condition only):")
                .contains("<- impl.NullKeyed, value(s) null:");
    }

    @Test
    void aContributionAgainstAVersionThreeTargetIsAdmittedUnchanged() {
        // The falsifier for every case above: with a current target the catalog is built and
        // the contribution dispatches, so the refusal is keyed on the version and nothing else.
        var catalog = FeatureCatalog.of(List.of(new LegacyMetadata<>(Checkout.class, 3)),
                List.of(contribution("impl.Streamlined", Map.of("STREAMLINED", STREAMLINED))));

        assertThat(catalog.variantSuppliersFor(Checkout.class)).containsOnlyKeys("STREAMLINED");
    }

    @Test
    void aStaleTargetNobodyContributesToIsNotRefused() {
        // Evaluated per CONTRIBUTION, never per metadata: the v1.1.x compatibility promise.
        var catalog = FeatureCatalog.of(List.of(new LegacyMetadata<>(Checkout.class, 2)), List.of());

        assertThat(catalog.metadataFor(Checkout.class)).isNotNull();
    }

    /** The refusal a single contribution against a target reporting the given version produces. */
    private String refusalOf(int reportedVersion) {
        return refusalMessageOf(List.of(new LegacyMetadata<>(Checkout.class, reportedVersion)),
                List.of(contribution("impl.Streamlined", Map.of("STREAMLINED", STREAMLINED))));
    }

    @SuppressWarnings("rawtypes")
    private String refusalMessageOf(List<? extends FeatureMetadata> metadata,
                                    List<? extends VariantContribution> contributions) {
        try {
            FeatureCatalog.of(metadata, contributions);
        } catch (FlagZenException refusal) {
            return refusal.getMessage();
        }
        throw new AssertionError("the catalog was built instead of refusing the stale target(s)");
    }

    @Test
    void aDefaultContributedFromAnotherModuleServesAFeatureWithNoneOfItsOwn() {
        var catalog = FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())), List.of(),
                List.of(new StubDefault<>(Checkout.class, "impl.Fallback", CLASSIC)));

        assertThat(catalog.defaultVariantSupplierFor(Checkout.class)).isSameAs(CLASSIC);
        assertThat(catalog.defaultVariantSupplierFor(Unpublished.class)).isNull();
    }

    @Test
    void aFeaturesOwnDefaultAnnouncingItselfIsOneClaimNotADispute() {
        var catalog = FeatureCatalog.of(List.of(new OwnDefaultMetadata(metadata(Map.of(), Map.of()), "app.Default")),
                List.of(), List.of(new StubDefault<>(Checkout.class, "app.Default", RIVAL)));

        assertThat(catalog.defaultVariantSupplierFor(Checkout.class)).isSameAs(CLASSIC);
    }

    @Test
    void twoContributedDefaultsAreRefusedNamingBothSortedWhateverTheDiscoveryOrder() {
        StubDefault<Checkout> zed = new StubDefault<>(Checkout.class, "z.Default", RIVAL);
        StubDefault<Checkout> alpha = new StubDefault<>(Checkout.class, "a.Default", CLASSIC);

        String zedFirst = defaultRefusalOf(List.of(metadata(Map.of(), Map.of())), List.of(zed, alpha));
        String alphaFirst = defaultRefusalOf(List.of(metadata(Map.of(), Map.of())), List.of(alpha, zed));

        assertThat(zedFirst).isEqualTo(alphaFirst)
                .contains("the default variant of flag 'checkout' (feature " + Checkout.class.getName() + ") is claimed by more than one class: a.Default, z.Default.");
    }

    @Test
    void aContributedDefaultCompetingWithTheFeaturesOwnIsRefused() {
        String refusal = defaultRefusalOf(
                List.of(new OwnDefaultMetadata(metadata(Map.of(), Map.of()), "app.Default")),
                List.of(new StubDefault<>(Checkout.class, "impl.Default", RIVAL)));

        assertThat(refusal).contains("is claimed by more than one class: app.Default, impl.Default.");
    }

    @Test
    void aDefaultContributedToAFeatureWithNoMetadataIsReportedAndDropped() {
        var catalog = FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())), List.of(),
                List.of(new StubDefault<Unpublished>(Unpublished.class, "impl.OrphanDefault", () -> () -> "orphan")));

        assertThat(catalog.defaultVariantSupplierFor(Checkout.class)).isNull();
        assertThat(warnings).singleElement().satisfies(warning -> assertThat(warning.getMessage())
                .contains("impl.OrphanDefault", Unpublished.class.getName()));
    }

    @Test
    void aDefaultContributedAgainstAnUnnamedOwnDefaultIsReportedAndNotUsed() {
        var catalog = FeatureCatalog.of(List.of(new DefaultingCheckoutMetadata(metadata(Map.of(), Map.of()))),
                List.of(), List.of(new StubDefault<>(Checkout.class, "impl.Fallback", RIVAL)));

        assertThat(catalog.defaultVariantSupplierFor(Checkout.class)).isSameAs(CLASSIC);
        assertThat(warnings).singleElement().satisfies(warning -> assertThat(warning.getMessage())
                .contains("impl.Fallback", Checkout.class.getName(), "does not name its default class"));
    }

    private static String defaultRefusalOf(List<FeatureMetadata<?>> metadata,
                                           List<DefaultVariantContribution<?>> defaults) {
        try {
            FeatureCatalog.of(metadata, List.of(), defaults);
            throw new AssertionError("the competing defaults were admitted");
        } catch (FlagZenException refusal) {
            return refusal.getMessage();
        }
    }

    @Test
    void aRequiredFeatureDeclaredCrossModuleIsRefusedWhenAValueIsStillUnimplemented() {
        assertThatThrownBy(() -> FeatureCatalog.of(
                List.of(new RequiredCheckoutMetadata(declaringMetadata(List.of("PREMIUM", "BASIC")), true)),
                List.of(contribution("impl.Basic", Map.of("BASIC", CLASSIC)))))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining("uses REQUIRED fallback and declares the variant value(s) PREMIUM,")
                .hasMessageContaining("implemented: BASIC.");
        assertThat(warnings).isEmpty();
    }

    @Test
    void aRequiredFeatureDeclaredCrossModuleWhoseDefaultComesFromAnotherModuleStarts() {
        var catalog = FeatureCatalog.of(
                List.of(new RequiredCheckoutMetadata(declaringMetadata(List.of("PREMIUM", "BASIC")), true)),
                List.of(contribution("impl.Basic", Map.of("BASIC", CLASSIC))),
                List.of(new StubDefault<>(Checkout.class, "impl.Fallback", RIVAL)));

        assertThat(catalog.defaultVariantSupplierFor(Checkout.class)).isSameAs(RIVAL);
        assertThat(warnings).isEmpty();
    }

    @Test
    void everyRefusableFeatureIsReportedInOneRefusalWhateverTheDiscoveryOrder() {
        FeatureMetadata<?> checkout = new RequiredCheckoutMetadata(declaringMetadata(List.of("BASIC")), true);
        FeatureMetadata<?> unpublished = new RequiredStubMetadata<>(Unpublished.class);

        String checkoutFirst = refusalOf(List.of(checkout, unpublished), List.of());
        String unpublishedFirst = refusalOf(List.of(unpublished, checkout), List.of());

        assertThat(checkoutFirst).isEqualTo(unpublishedFirst)
                .contains("1. ", "2. ", "flag 'checkout'", "flag 'unpublished'");
        assertThat(checkoutFirst.indexOf("flag 'checkout'")).isLessThan(checkoutFirst.indexOf("flag 'unpublished'"));
    }

    @Test
    void aRequiredFeatureThatDeclaredNothingIsOnlyWarnedAbout() {
        FeatureCatalog.of(List.of(new RequiredCheckoutMetadata(declaringMetadata(List.of("PREMIUM")), false)),
                List.of());

        assertThat(warnings).singleElement()
                .satisfies(warning -> assertThat(warning.getMessage()).contains("implemented: (none)."));
    }

    @Test
    void aRequiredFeatureDeclaredCrossModuleThatIsCompleteStarts() {
        var catalog = FeatureCatalog.of(
                List.of(new RequiredCheckoutMetadata(declaringMetadata(List.of("BASIC")), true)),
                List.of(contribution("impl.Basic", Map.of("BASIC", CLASSIC))));

        assertThat(catalog.variantSuppliersFor(Checkout.class)).containsOnlyKeys("BASIC");
        assertThat(warnings).isEmpty();
    }

    private static String refusalOf(List<FeatureMetadata<?>> metadata, List<VariantContribution<?>> contributions) {
        try {
            FeatureCatalog.of(metadata, contributions);
            throw new AssertionError("the competing claims were admitted");
        } catch (FlagZenException refusal) {
            return refusal.getMessage();
        }
    }

    private static String refusalOf(List<VariantContribution<Checkout>> contributions) {
        try {
            FeatureCatalog.of(List.of(metadata(Map.of(), Map.of())), contributions);
            throw new AssertionError("the competing claims were admitted");
        } catch (FlagZenException refusal) {
            return refusal.getMessage();
        }
    }

    @Test
    void claimAgainstMetadataThatNamesNoVariantClassKeepsTheIncumbent() {
        var catalog = FeatureCatalog.of(
                List.of(metadata(Map.of("CLASSIC", CLASSIC), Map.of())),
                List.of(contribution("impl.Classic", Map.of("CLASSIC", RIVAL))));

        assertThat(catalog.variantSuppliersFor(Checkout.class).get("CLASSIC")).isSameAs(CLASSIC);
        assertThat(warnings).singleElement().satisfies(warning -> assertThat(warning.getMessage())
                .contains("'CLASSIC'", "impl.Classic", "does not name its variant class"));
    }

    @Test
    void contributionToAFeatureWithNoMetadataIsReportedAndNotMerged() {
        var catalog = FeatureCatalog.of(
                List.of(metadata(Map.of("CLASSIC", CLASSIC), Map.of("CLASSIC", "app.Classic"))),
                List.of(new StubContribution<>(Unpublished.class, "impl.Orphan",
                        Map.of("STREAMLINED", () -> () -> "orphan"))));

        assertThat(catalog.featureTypes()).containsOnly(Checkout.class);
        assertThat(catalog.variantSuppliersFor(Unpublished.class)).isEmpty();
        assertThat(catalog.variantSuppliersFor(Checkout.class)).containsOnlyKeys("CLASSIC");
        assertThat(warnings).singleElement().satisfies(warning -> assertThat(warning.getMessage())
                .contains("impl.Orphan", Unpublished.class.getName(), "no FeatureMetadata"));
    }

    @Test
    void mergeReadsTheFeaturesOwnVariantsWhenAskedNotWhenTheCatalogIsBuilt() {
        Map<String, Supplier<Checkout>> ownVariants = new LinkedHashMap<>();
        var catalog = FeatureCatalog.of(List.of(metadata(ownVariants, Map.of())), List.of());

        ownVariants.put("CLASSIC", CLASSIC);

        assertThat(catalog.variantSuppliersFor(Checkout.class)).containsOnlyKeys("CLASSIC");
    }

    @Test
    void twoMetadataClassesForOneFeatureAreRefusedNamingBoth() {
        FeatureMetadata<Checkout> first = metadata(Map.of("CLASSIC", CLASSIC), Map.of());
        FeatureMetadata<Checkout> second = new RivalCheckoutMetadata(metadata(Map.of(), Map.of()));
        String[] sortedNames = Stream.of(first, second)
                .map(m -> m.getClass().getName()).sorted().toArray(String[]::new);

        assertThatThrownBy(() -> FeatureCatalog.of(List.of(first, second), List.of()))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining(Checkout.class.getName())
                .hasMessageContaining(sortedNames[0] + ", " + sortedNames[1]);
    }

    @Test
    void twoMetadataClassesForOneFeatureAreRefusedNamingBothSortedWhateverTheDiscoveryOrder() {
        FeatureMetadata<Checkout> first = metadata(Map.of("CLASSIC", CLASSIC), Map.of());
        FeatureMetadata<Checkout> second = new RivalCheckoutMetadata(metadata(Map.of(), Map.of()));
        String[] sortedNames = Stream.of(first, second)
                .map(m -> m.getClass().getName()).sorted().toArray(String[]::new);

        assertThatThrownBy(() -> FeatureCatalog.of(List.of(second, first), List.of()))
                .hasMessageContaining(sortedNames[0] + ", " + sortedNames[1]);
    }

    @Test
    void everyFeatureWithTwoMetadataClassesIsListedInOneRefusalWhateverTheDiscoveryOrder() {
        FeatureMetadata<?> checkoutA = new FirstMetadata<>(Checkout.class, "checkout");
        FeatureMetadata<?> checkoutB = new RivalCheckoutMetadata(metadata(Map.of(), Map.of()));
        FeatureMetadata<?> unpublishedA = new FirstMetadata<>(Unpublished.class, "unpublished");
        FeatureMetadata<?> unpublishedB = new SecondMetadata<>(Unpublished.class, "unpublished");

        String forward = refusalOf(List.of(checkoutA, checkoutB, unpublishedA, unpublishedB), List.of());
        String reversed = refusalOf(List.of(unpublishedB, unpublishedA, checkoutB, checkoutA), List.of());

        assertThat(forward).isEqualTo(reversed);
        assertThat(forward).contains(Checkout.class.getName(), Unpublished.class.getName(),
                FirstMetadata.class.getName() + ", " + SecondMetadata.class.getName());
        assertThat(forward.indexOf(Checkout.class.getName()))
                .isLessThan(forward.indexOf(Unpublished.class.getName()));
    }

    /** Minimal metadata for any feature type; only its class name matters to the duplicate rule. */
    private record FirstMetadata<T>(Class<T> featureType, String flagKey) implements FeatureMetadata<T> {
        @Override
        public FallbackStrategy fallbackStrategy() {
            return FallbackStrategy.EXCEPTION;
        }

        @Override
        public Map<String, Supplier<T>> variantSuppliers() {
            return Map.of();
        }

        @Override
        public Supplier<T> defaultVariantSupplier() {
            return null;
        }

        @Override
        public T createProxy(FlagProvider flagProvider, Map<String, Supplier<T>> variants,
                             Supplier<T> defaultVariant) {
            throw new UnsupportedOperationException();
        }
    }

    /** A second, differently named metadata class for the same feature type. */
    private record SecondMetadata<T>(Class<T> featureType, String flagKey) implements FeatureMetadata<T> {
        @Override
        public FallbackStrategy fallbackStrategy() {
            return FallbackStrategy.EXCEPTION;
        }

        @Override
        public Map<String, Supplier<T>> variantSuppliers() {
            return Map.of();
        }

        @Override
        public Supplier<T> defaultVariantSupplier() {
            return null;
        }

        @Override
        public T createProxy(FlagProvider flagProvider, Map<String, Supplier<T>> variants,
                             Supplier<T> defaultVariant) {
            throw new UnsupportedOperationException();
        }
    }

    @Test
    void theSameMetadataDiscoveredTwiceIsNotADuplicate() {
        FeatureMetadata<Checkout> checkout = metadata(Map.of("CLASSIC", CLASSIC), Map.of());

        var catalog = FeatureCatalog.of(List.of(checkout, checkout), List.of());

        assertThat(catalog.metadataFor(Checkout.class)).isSameAs(checkout);
    }

    @Test
    void mergedVariantsCannotBeModifiedByTheProxyThatReceivesThem() {
        var catalog = FeatureCatalog.of(
                List.of(metadata(Map.of("CLASSIC", CLASSIC), Map.of("CLASSIC", "app.Classic"))),
                List.of(contribution("impl.Streamlined", Map.of("STREAMLINED", STREAMLINED))));

        assertThatThrownBy(() -> catalog.variantSuppliersFor(Checkout.class).clear())
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void exposesTheDiscoveredMetadata() {
        FeatureMetadata<Checkout> checkout = metadata(Map.of(), Map.of());
        var catalog = FeatureCatalog.of(List.of(checkout), List.of());

        assertThat(catalog.metadataFor(Checkout.class)).isSameAs(checkout);
        assertThat(catalog.metadataFor(Unpublished.class)).isNull();
        assertThat(catalog.allMetadata()).containsExactly(checkout);
    }

    private static FeatureMetadata<Checkout> metadata(Map<String, Supplier<Checkout>> variants,
                                                      Map<String, String> classNames) {
        return metadata(variants, classNames, Optional.empty());
    }

    /** Metadata that REPORTS the values its feature declares, as FlagZen >= 2.0.0 generates. */
    private static FeatureMetadata<Checkout> declaringMetadata(List<String> declaredValues) {
        return metadata(Map.of(), Map.of(), Optional.of(declaredValues));
    }

    private static FeatureMetadata<Checkout> metadata(Map<String, Supplier<Checkout>> variants,
                                                      Map<String, String> classNames,
                                                      Optional<List<String>> declaredValues) {
        return new FeatureMetadata<>() {
            /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
            @Override
            public int metadataVersion() {
                return 3;
            }

            @Override
            public Optional<List<String>> declaredVariantValues() {
                return declaredValues;
            }

            @Override
            public Class<Checkout> featureType() {
                return Checkout.class;
            }

            @Override
            public String flagKey() {
                return "checkout";
            }

            @Override
            public FallbackStrategy fallbackStrategy() {
                return FallbackStrategy.EXCEPTION;
            }

            @Override
            public Map<String, Supplier<Checkout>> variantSuppliers() {
                return variants;
            }

            @Override
            public Supplier<Checkout> defaultVariantSupplier() {
                return null;
            }

            @Override
            public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> suppliers,
                                        Supplier<Checkout> defaultVariant) {
                throw new UnsupportedOperationException("the catalog never creates proxies");
            }

            @Override
            public Map<String, String> variantClassNames() {
                return classNames;
            }
        };
    }

    private static VariantContribution<Checkout> contribution(String contributingClassName,
                                                              Map<String, Supplier<Checkout>> suppliers) {
        return new StubContribution<>(Checkout.class, contributingClassName, suppliers);
    }

    /** A second, differently named metadata class claiming {@link Checkout}. */
    private record RivalCheckoutMetadata(FeatureMetadata<Checkout> delegate) implements FeatureMetadata<Checkout> {
        /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
        @Override
        public int metadataVersion() {
            return delegate.metadataVersion();
        }

        @Override
        public Class<Checkout> featureType() {
            return delegate.featureType();
        }

        @Override
        public String flagKey() {
            return delegate.flagKey();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return delegate.fallbackStrategy();
        }

        @Override
        public Map<String, Supplier<Checkout>> variantSuppliers() {
            return delegate.variantSuppliers();
        }

        @Override
        public Supplier<Checkout> defaultVariantSupplier() {
            return delegate.defaultVariantSupplier();
        }

        @Override
        public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> suppliers,
                                    Supplier<Checkout> defaultVariant) {
            return delegate.createProxy(flagProvider, suppliers, defaultVariant);
        }
    }

    /** The same feature, declaring an INT value type. */
    private record IntCheckoutMetadata(FeatureMetadata<Checkout> delegate) implements FeatureMetadata<Checkout> {
        /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
        @Override
        public int metadataVersion() {
            return delegate.metadataVersion();
        }

        @Override
        public Class<Checkout> featureType() {
            return delegate.featureType();
        }

        @Override
        public String flagKey() {
            return delegate.flagKey();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return delegate.fallbackStrategy();
        }

        @Override
        public Map<String, Supplier<Checkout>> variantSuppliers() {
            return delegate.variantSuppliers();
        }

        @Override
        public Supplier<Checkout> defaultVariantSupplier() {
            return delegate.defaultVariantSupplier();
        }

        @Override
        public Optional<FeatureType> valueType() {
            return Optional.of(FeatureType.INT);
        }

        @Override
        public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> suppliers,
                                    Supplier<Checkout> defaultVariant) {
            return delegate.createProxy(flagProvider, suppliers, defaultVariant);
        }
    }

    /** The same feature, using REQUIRED fallback, optionally declared cross-module. */
    private record RequiredCheckoutMetadata(FeatureMetadata<Checkout> delegate, boolean declared)
            implements FeatureMetadata<Checkout> {
        /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
        @Override
        public int metadataVersion() {
            return delegate.metadataVersion();
        }

        @Override
        public Class<Checkout> featureType() {
            return delegate.featureType();
        }

        @Override
        public String flagKey() {
            return delegate.flagKey();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return FallbackStrategy.REQUIRED;
        }

        @Override
        public Map<String, Supplier<Checkout>> variantSuppliers() {
            return delegate.variantSuppliers();
        }

        @Override
        public Supplier<Checkout> defaultVariantSupplier() {
            return delegate.defaultVariantSupplier();
        }

        @Override
        public Optional<List<String>> declaredVariantValues() {
            return delegate.declaredVariantValues();
        }

        @Override
        public boolean crossModuleDeclared() {
            return declared;
        }

        @Override
        public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> suppliers,
                                    Supplier<Checkout> defaultVariant) {
            return delegate.createProxy(flagProvider, suppliers, defaultVariant);
        }
    }

    /** The same feature, dispatching by condition or order. */
    private record OrderedCheckoutMetadata(FeatureMetadata<Checkout> delegate) implements FeatureMetadata<Checkout> {
        /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
        @Override
        public int metadataVersion() {
            return delegate.metadataVersion();
        }

        @Override
        public Class<Checkout> featureType() {
            return delegate.featureType();
        }

        @Override
        public String flagKey() {
            return delegate.flagKey();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return delegate.fallbackStrategy();
        }

        @Override
        public Map<String, Supplier<Checkout>> variantSuppliers() {
            return delegate.variantSuppliers();
        }

        @Override
        public Supplier<Checkout> defaultVariantSupplier() {
            return delegate.defaultVariantSupplier();
        }

        @Override
        public boolean orderedDispatch() {
            return true;
        }

        @Override
        public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> suppliers,
                                    Supplier<Checkout> defaultVariant) {
            return delegate.createProxy(flagProvider, suppliers, defaultVariant);
        }
    }

    /** The same feature, shipping its own named {@code @DefaultVariant} answering with CLASSIC. */
    private record OwnDefaultMetadata(FeatureMetadata<Checkout> delegate, String defaultClassName)
            implements FeatureMetadata<Checkout> {
        /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
        @Override
        public int metadataVersion() {
            return delegate.metadataVersion();
        }

        @Override
        public Class<Checkout> featureType() {
            return delegate.featureType();
        }

        @Override
        public String flagKey() {
            return delegate.flagKey();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return delegate.fallbackStrategy();
        }

        @Override
        public Map<String, Supplier<Checkout>> variantSuppliers() {
            return delegate.variantSuppliers();
        }

        @Override
        public Supplier<Checkout> defaultVariantSupplier() {
            return CLASSIC;
        }

        @Override
        public String defaultVariantClassName() {
            return defaultClassName;
        }

        @Override
        public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> suppliers,
                                    Supplier<Checkout> defaultVariant) {
            return delegate.createProxy(flagProvider, suppliers, defaultVariant);
        }
    }

    private record StubDefault<T>(Class<T> featureType, String contributingClassName, Supplier<T> supplier)
            implements DefaultVariantContribution<T> {
    }

    /** The same feature, shipping a {@code @DefaultVariant}. */
    private record DefaultingCheckoutMetadata(FeatureMetadata<Checkout> delegate) implements FeatureMetadata<Checkout> {
        /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
        @Override
        public int metadataVersion() {
            return delegate.metadataVersion();
        }

        @Override
        public Class<Checkout> featureType() {
            return delegate.featureType();
        }

        @Override
        public String flagKey() {
            return delegate.flagKey();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return delegate.fallbackStrategy();
        }

        @Override
        public Map<String, Supplier<Checkout>> variantSuppliers() {
            return delegate.variantSuppliers();
        }

        @Override
        public Supplier<Checkout> defaultVariantSupplier() {
            return CLASSIC;
        }

        @Override
        public Optional<List<String>> declaredVariantValues() {
            return delegate.declaredVariantValues();
        }

        @Override
        public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> suppliers,
                                    Supplier<Checkout> defaultVariant) {
            return delegate.createProxy(flagProvider, suppliers, defaultVariant);
        }
    }

    /** A REQUIRED feature of any type, declared cross-module, declaring the value ALPHA. */
    private record RequiredStubMetadata<T>(Class<T> featureType) implements FeatureMetadata<T> {
        /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
        @Override
        public int metadataVersion() {
            return 3;
        }

        @Override
        public String flagKey() {
            return featureType.getSimpleName().toLowerCase();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return FallbackStrategy.REQUIRED;
        }

        @Override
        public Map<String, Supplier<T>> variantSuppliers() {
            return Map.of();
        }

        @Override
        public Supplier<T> defaultVariantSupplier() {
            return null;
        }

        @Override
        public Optional<List<String>> declaredVariantValues() {
            return Optional.of(List.of("ALPHA"));
        }

        @Override
        public boolean crossModuleDeclared() {
            return true;
        }

        @Override
        public T createProxy(FlagProvider flagProvider, Map<String, Supplier<T>> suppliers,
                             Supplier<T> defaultVariant) {
            throw new UnsupportedOperationException("the catalog never creates proxies");
        }
    }

    /**
     * Metadata that reports a chosen {@code metadataVersion}, and -- exactly as metadata
     * generated before FlagZen 2.0.0 does -- reports none of the facts the cross-module
     * checks read: no declared variant values, no value type, no variant class names.
     */
    private record LegacyMetadata<T>(Class<T> featureType, int reportedVersion)
            implements FeatureMetadata<T> {
        @Override
        public int metadataVersion() {
            return reportedVersion;
        }

        @Override
        public String flagKey() {
            return featureType.getSimpleName().toLowerCase();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return FallbackStrategy.EXCEPTION;
        }

        @Override
        public Map<String, Supplier<T>> variantSuppliers() {
            return Map.of();
        }

        @Override
        public Supplier<T> defaultVariantSupplier() {
            return null;
        }

        @Override
        public T createProxy(FlagProvider flagProvider, Map<String, Supplier<T>> suppliers,
                             Supplier<T> defaultVariant) {
            throw new UnsupportedOperationException("the catalog never creates proxies");
        }
    }

    /** Metadata for any feature type, with no variants of its own. */
    private record StubMetadata<T>(Class<T> featureType) implements FeatureMetadata<T> {
        /** Reports the version current FlagZen generates, so the stub is admitted as a freshly compiled module is. */
        @Override
        public int metadataVersion() {
            return 3;
        }

        @Override
        public String flagKey() {
            return featureType.getSimpleName().toLowerCase();
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return FallbackStrategy.EXCEPTION;
        }

        @Override
        public Map<String, Supplier<T>> variantSuppliers() {
            return Map.of();
        }

        @Override
        public Supplier<T> defaultVariantSupplier() {
            return null;
        }

        @Override
        public T createProxy(FlagProvider flagProvider, Map<String, Supplier<T>> suppliers,
                             Supplier<T> defaultVariant) {
            throw new UnsupportedOperationException("the catalog never creates proxies");
        }
    }

    /**
     * Carries both compile-time facts the real generated contribution reports, so a stub
     * can never admit a contribution the real one would have been refused for.
     */
    private record StubContribution<T>(Class<T> featureType, String contributingClassName,
                                       Map<String, Supplier<T>> variantSuppliers,
                                       boolean featureVisibleAtCompileTime,
                                       boolean declaresConditionOrOrder)
            implements VariantContribution<T> {

        /**
         * A plain contribution from another module: compiled without its feature and
         * declaring neither an order nor a condition, which is what the merge tests here
         * are about. A test about the unevaluable-contribution refusal, or about a feature's
         * own variant announcing itself, states both facts explicitly.
         */
        StubContribution(Class<T> featureType, String contributingClassName,
                         Map<String, Supplier<T>> variantSuppliers) {
            this(featureType, contributingClassName, variantSuppliers, false, false);
        }
    }
}
