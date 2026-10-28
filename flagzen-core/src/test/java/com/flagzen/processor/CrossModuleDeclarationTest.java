package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;
import java.io.IOException;

import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test: the cross-module declaration on a @Feature interface (ADR-032).
 *
 * <p>Covers the three declared behaviours the acceptance chain does not reach, which is
 * about a REQUIRED feature and about javac diagnostics only:
 *
 * <ul>
 *   <li>a NON-REQUIRED feature that declares itself cross-module is silent about unused
 *       variants -- it promised no totality, so it gets no deferral warning either, and
 *       the ADR-029 noise about values implemented elsewhere is exactly what the
 *       declaration removes;</li>
 *   <li>the declaration reaches the generated metadata, through either channel, as the
 *       only runtime channel for a CLASS-retained compile-time fact;</li>
 *   <li>generated metadata stamps contract version 3, now that all six version-3 members
 *       are emitted.</li>
 * </ul>
 *
 * <p>Port-to-port: the Java compiler running the published processor (driving port), with
 * the compilation's diagnostics and generated sources as the observation.
 */
class CrossModuleDeclarationTest {

    private static final String FLAGZEN_WARNING_MARKER = "[flagzen]";
    private static final String DECLARATION = "@SuppressWarnings(\"flagzen:cross-module-variants\")\n";
    private static final String DECLARATION_OPTION = "-Aflagzen.crossModuleVariants=on";

    @Test
    void aDeclaredNonRequiredFeatureIsSilentAboutValuesImplementedElsewhere() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureSource("NOOP", DECLARATION));

        assertThat(compilation.errors()).isEmpty();
        // Falsifier: the ADR-029 warning still fires, once per declared value, in the one
        // compilation that can never see the implementations.
        assertThat(compilation.warnings())
                .noneMatch(warning -> warning.getMessage(null).contains(FLAGZEN_WARNING_MARKER));
    }

    @Test
    void aDeclaredNonRequiredFeatureIsSilentThroughTheBuildWideChannelToo() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .withOptions(DECLARATION_OPTION)
                .compile(featureSource("NOOP", ""));

        assertThat(compilation.errors()).isEmpty();
        assertThat(compilation.warnings())
                .noneMatch(warning -> warning.getMessage(null).contains(FLAGZEN_WARNING_MARKER));
    }

    @Test
    void anUndeclaredNonRequiredFeatureStillWarnsAboutItsUnimplementedValues() {
        // The discriminator for the two tests above: without a declaration the ADR-029
        // warning is unchanged, so their silence is the declaration being read and not the
        // warning having been removed for everyone.
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureSource("NOOP", ""));

        assertThat(compilation.warnings())
                .anyMatch(warning -> warning.getMessage(null).contains(FLAGZEN_WARNING_MARKER));
    }

    @Test
    void generatedMetadataCarriesTheDeclarationFromTheInterface() throws IOException {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureSource("NOOP", DECLARATION));

        assertThat(generatedMetadata(compilation))
                .containsPattern("public boolean crossModuleDeclared\\(\\)\\s*\\{\\s*return true;");
    }

    @Test
    void generatedMetadataCarriesTheDeclarationFromTheBuildWideOption() throws IOException {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .withOptions(DECLARATION_OPTION)
                .compile(featureSource("NOOP", ""));

        assertThat(generatedMetadata(compilation))
                .containsPattern("public boolean crossModuleDeclared\\(\\)\\s*\\{\\s*return true;");
    }

    @Test
    void generatedMetadataReportsNoDeclarationForAFeatureThatMadeNone() throws IOException {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureSource("NOOP", ""));

        assertThat(generatedMetadata(compilation))
                .containsPattern("public boolean crossModuleDeclared\\(\\)\\s*\\{\\s*return false;");
    }

    @Test
    void generatedMetadataStampsContractVersionThree() throws IOException {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureSource("NOOP", ""));

        assertThat(generatedMetadata(compilation))
                .containsPattern("public int metadataVersion\\(\\)\\s*\\{\\s*return 3;");
    }

    @Test
    void aDeclaredRequiredFeatureWarnsOnceNamingWhatItOwesAndWhatItHas() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureSource("REQUIRED", DECLARATION), basicVariant());

        assertThat(compilation.errors()).isEmpty();
        assertThat(compilation.warnings())
                .filteredOn(warning -> warning.getMessage(null).contains("uses REQUIRED fallback"))
                .singleElement()
                .satisfies(warning -> assertThat(warning.getMessage(null))
                        .contains("declares the variant value(s) PREMIUM that this compilation implements nowhere",
                                "implemented: BASIC.", "deferred and is made at startup"));
    }

    @Test
    void aDeclaredRequiredFeatureItsOwnModuleCompletesDoesNotWarn() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureSource("REQUIRED", DECLARATION), basicVariant(), premiumVariant());

        assertThat(compilation.errors()).isEmpty();
        assertThat(compilation.warnings())
                .noneMatch(warning -> warning.getMessage(null).contains("uses REQUIRED fallback"));
    }

    private static JavaFileObject basicVariant() {
        return variantSource("BasicPlan", "BASIC");
    }

    private static JavaFileObject premiumVariant() {
        return variantSource("PremiumPlan", "PREMIUM");
    }

    private static JavaFileObject variantSource(String simpleName, String value) {
        return JavaFileObjects.forSourceString("com.example." + simpleName, """
                package com.example;

                import com.flagzen.Variant;

                @Variant(value = "%s", of = PlanTier.class)
                public class %s implements PlanTier {
                    @Override
                    public String execute() {
                        return "%s";
                    }
                }
                """.formatted(value, simpleName, value));
    }

    @Test
    void aVariantEnumOnATypedFeatureFailsTheBuild() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(JavaFileObjects.forSourceString("com.example.PlanTier", """
                        package com.example;

                        import com.flagzen.Feature;
                        import com.flagzen.FeatureType;

                        @Feature(value = "plan-tier", type = FeatureType.INT)
                        public interface PlanTier {

                            String execute();

                            enum Variant { CONSERVATIVE, AGGRESSIVE }
                        }
                        """));

        // A Variant enum names STRING values; a typed feature's variants are keyed by their
        // typed value, which no constant can equal. Without this error the enum would decide
        // REQUIRED coverage at compile time while startup, reading no declared values, could
        // never check it.
        assertThat(compilation.errors())
                .singleElement()
                .satisfies(error -> assertThat(error.getMessage(null))
                        .contains("plan-tier", "INT", "Variant enum", "STRING"));
    }

    private static String generatedMetadata(Compilation compilation) throws IOException {
        var sourceFile = compilation.generatedSourceFile("com.example.PlanTier_FlagZenMetadata");
        assertThat(sourceFile).isPresent();
        return sourceFile.get().getCharContent(false).toString();
    }

    /** Fixture fact: a feature interface, and not one @Variant of it anywhere. */
    private static JavaFileObject featureSource(String fallback, String declaration) {
        return JavaFileObjects.forSourceString(
                "com.example.PlanTier",
                """
                package com.example;

                import com.flagzen.FallbackStrategy;
                import com.flagzen.Feature;

                @Feature(value = "plan-tier", fallback = FallbackStrategy.%s)
                %spublic interface PlanTier {

                    String execute();

                    enum Variant { BASIC, PREMIUM }
                }
                """.formatted(fallback, declaration)
        );
    }
}
