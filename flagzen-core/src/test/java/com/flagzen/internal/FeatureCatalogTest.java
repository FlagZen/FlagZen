package com.flagzen.internal;

import com.flagzen.FallbackStrategy;
import com.flagzen.FlagZenException;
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
import java.util.function.Supplier;
import java.util.stream.Stream;
import java.util.logging.Handler;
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
                List.of(contribution("app.Classic", Map.of("CLASSIC", RIVAL))));

        Map<String, Supplier<?>> merged = catalog.variantSuppliersFor(Checkout.class);

        assertThat(merged.get("CLASSIC")).isSameAs(CLASSIC);
        assertThat(warnings).isEmpty();
    }

    @Test
    void competingClaimsKeepTheSortedFirstClassRegardlessOfDiscoveryOrder() {
        var featureOwned = FeatureCatalog.of(
                List.of(metadata(Map.of("CLASSIC", CLASSIC), Map.of("CLASSIC", "b.Classic"))),
                List.of(contribution("a.Classic", Map.of("CLASSIC", RIVAL))));
        var contributedFirst = FeatureCatalog.of(
                List.of(metadata(Map.of(), Map.of())),
                List.of(contribution("b.Classic", Map.of("CLASSIC", CLASSIC)),
                        contribution("a.Classic", Map.of("CLASSIC", RIVAL))));
        var contributedReversed = FeatureCatalog.of(
                List.of(metadata(Map.of(), Map.of())),
                List.of(contribution("a.Classic", Map.of("CLASSIC", RIVAL)),
                        contribution("b.Classic", Map.of("CLASSIC", CLASSIC))));

        assertThat(featureOwned.variantSuppliersFor(Checkout.class).get("CLASSIC")).isSameAs(RIVAL);
        assertThat(contributedFirst.variantSuppliersFor(Checkout.class).get("CLASSIC")).isSameAs(RIVAL);
        assertThat(contributedReversed.variantSuppliersFor(Checkout.class).get("CLASSIC")).isSameAs(RIVAL);
        assertThat(warnings).hasSize(3).allSatisfy(warning -> assertThat(warning.getMessage())
                .contains("'CLASSIC'", "a.Classic and b.Classic", "Keeping a.Classic"));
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
        assertThatThrownBy(() -> FeatureCatalog.of(List.of(second, first), List.of()))
                .hasMessageContaining(sortedNames[0] + ", " + sortedNames[1]);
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
        return new FeatureMetadata<>() {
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

    private record StubContribution<T>(Class<T> featureType, String contributingClassName,
                                       Map<String, Supplier<T>> variantSuppliers)
            implements VariantContribution<T> {
    }
}
