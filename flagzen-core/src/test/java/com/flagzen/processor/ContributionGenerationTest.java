package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit test: every @Variant class announces itself through one generated
 * VariantContribution per (variant, feature) pair, emitted in the variant's own
 * package and listed in META-INF/services (ADR-031).
 * Port-to-port: Java compiler (driving port) -> FlagZenProcessor -> generated contribution
 * source and service file (driven port output).
 */
class ContributionGenerationTest {

    private static final String SERVICE_FILE = "META-INF/services/com.flagzen.spi.VariantContribution";

    @Test
    void repeatedVariantForOneFeatureYieldsOneContributionCarryingEveryValue() {
        JavaFileObject checkoutFlow = JavaFileObjects.forSourceString(
                "com.example.api.CheckoutFlow",
                """
                package com.example.api;

                import com.flagzen.Feature;

                @Feature("checkout-flow")
                public interface CheckoutFlow {
                }
                """
        );

        JavaFileObject sharedVariant = JavaFileObjects.forSourceString(
                "com.example.impl.FastCheckout",
                """
                package com.example.impl;

                import com.example.api.CheckoutFlow;
                import com.flagzen.Variant;

                @Variant(value = "STREAMLINED", of = CheckoutFlow.class)
                @Variant(value = "EXPRESS", of = CheckoutFlow.class)
                public class FastCheckout implements CheckoutFlow {
                }
                """
        );

        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(checkoutFlow, sharedVariant);

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.FastCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .containsMatch("\"STREAMLINED\", \\(Supplier<CheckoutFlow>\\) FastCheckout::new,\\s+"
                        + "\"EXPRESS\", \\(Supplier<CheckoutFlow>\\) FastCheckout::new\\)");
        assertThat(compilation)
                .generatedFile(StandardLocation.CLASS_OUTPUT, SERVICE_FILE)
                .contentsAsUtf8String()
                .isEqualTo("com.example.impl.FastCheckout_CheckoutFlow_FlagZenContribution\n");
    }

    @Test
    void recordVariantIsAnnouncedLikeAClass() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(publicFeature(), JavaFileObjects.forSourceString(
                        "com.example.impl.RecordCheckout",
                        """
                        package com.example.impl;

                        import com.example.api.CheckoutFlow;
                        import com.flagzen.Variant;

                        @Variant(value = "RECORD", of = CheckoutFlow.class)
                        public record RecordCheckout() implements CheckoutFlow {
                        }
                        """
                ));

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedFile(StandardLocation.CLASS_OUTPUT, SERVICE_FILE)
                .contentsAsUtf8String()
                .isEqualTo("com.example.impl.RecordCheckout_CheckoutFlow_FlagZenContribution\n");
    }

    @Test
    void aPlainVariantCompiledWithItsFeatureAnnouncesBothCompileTimeFacts() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(publicFeature(), variant("PlainCheckout", "@Variant(value = \"PLAIN\", of = CheckoutFlow.class)"));

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.PlainCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .containsMatch("featureVisibleAtCompileTime\\(\\) \\{\\s+return true;");
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.PlainCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .containsMatch("declaresConditionOrOrder\\(\\) \\{\\s+return false;");
    }

    @Test
    void aVariantDeclaringAnOrderAnnouncesIt() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(publicFeature(),
                        variant("FirstCheckout", "@Variant(value = \"FIRST\", of = CheckoutFlow.class, order = 1)"));

        assertThat(compilation)
                .generatedSourceFile("com.example.impl.FirstCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .containsMatch("declaresConditionOrOrder\\(\\) \\{\\s+return true;");
    }

    @Test
    void aVariantDeclaringAnOrderButNoValueIsStillAnnounced() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(publicFeature(), variant("LastCheckout", "@Variant(of = CheckoutFlow.class, order = 3)"));

        assertThat(compilation)
                .generatedSourceFile("com.example.impl.LastCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .containsMatch("declaresConditionOrOrder\\(\\) \\{\\s+return true;");
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.LastCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("return Map.of()");
    }

    @Test
    void aVariantDeclaringAConditionButNoValueIsStillAnnounced() {
        JavaFileObject predicate = JavaFileObjects.forSourceString("com.example.impl.IsEnterprise", """
                package com.example.impl;

                import java.util.function.Predicate;

                public class IsEnterprise implements Predicate<String> {
                    @Override
                    public boolean test(String s) { return "enterprise".equals(s); }
                }
                """);
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(publicFeature(), predicate, variant("EnterpriseCheckout",
                        "@Variant(of = CheckoutFlow.class, when = @com.flagzen.Condition(matches = IsEnterprise.class))"));

        assertThat(compilation)
                .generatedSourceFile("com.example.impl.EnterpriseCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .containsMatch("declaresConditionOrOrder\\(\\) \\{\\s+return true;");
    }

    @Test
    void aValueAnnotationJoinedByAnOrderOnlyAnnotationAnnouncesTheOrder() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(publicFeature(), variant("MixedCheckout",
                        "@Variant(value = \"MIXED\", of = CheckoutFlow.class)\n@Variant(of = CheckoutFlow.class, order = 2)"));

        assertThat(compilation)
                .generatedSourceFile("com.example.impl.MixedCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .containsMatch("declaresConditionOrOrder\\(\\) \\{\\s+return true;");
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.MixedCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("\"MIXED\"");
    }

    @Test
    void anOrderOnlyAnnotationJoinedByAValueAnnotationAnnouncesTheOrder() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(publicFeature(), variant("ReversedCheckout",
                        "@Variant(of = CheckoutFlow.class, order = 2)\n@Variant(value = \"REVERSED\", of = CheckoutFlow.class)"));

        assertThat(compilation)
                .generatedSourceFile("com.example.impl.ReversedCheckout_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .containsMatch("declaresConditionOrOrder\\(\\) \\{\\s+return true;");
    }

    private static JavaFileObject variant(String simpleName, String annotation) {
        return JavaFileObjects.forSourceString("com.example.impl." + simpleName, """
                package com.example.impl;

                import com.example.api.CheckoutFlow;
                import com.flagzen.Variant;

                %s
                public class %s implements CheckoutFlow {
                }
                """.formatted(annotation, simpleName));
    }

    @Test
    void whenTrueAndWhenFalseVariantsAreAnnouncedUnderTheirBooleanKeys() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(booleanFeature("Toggle"), booleanFeature("Banner"),
                        sugar("ToggleOn", "@com.flagzen.WhenTrue(of = Toggle.class)", "Toggle"),
                        sugar("ToggleOff", "@com.flagzen.WhenFalse", "Toggle, java.io.Serializable"));

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.ToggleOn_Toggle_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("\"true\", (Supplier<Toggle>) ToggleOn::new");
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.ToggleOff_Toggle_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("\"false\", (Supplier<Toggle>) ToggleOff::new");
    }

    @Test
    void repeatedSugarAnnotationsAnnounceOneContributionPerFeature() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(booleanFeature("Toggle"), booleanFeature("Banner"),
                        sugar("BothOn", "@com.flagzen.WhenTrue(of = Toggle.class)\n@com.flagzen.WhenTrue(of = Banner.class)",
                                "Toggle, Banner"),
                        sugar("BothOff", "@com.flagzen.WhenFalse(of = Toggle.class)\n@com.flagzen.WhenFalse(of = Banner.class)",
                                "Toggle, Banner"));

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.BothOn_Banner_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("\"true\", (Supplier<Banner>) BothOn::new");
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.BothOff_Toggle_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("\"false\", (Supplier<Toggle>) BothOff::new");
    }

    @Test
    void aSugarVariantImplementingTwoFeaturesWithoutNamingOneIsNotAnnounced() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(booleanFeature("Toggle"), booleanFeature("Banner"),
                        sugar("Ambiguous", "@com.flagzen.WhenTrue", "Toggle, Banner"));

        assertTrue(compilation.generatedSourceFiles().stream()
                .noneMatch(file -> file.getName().contains("Ambiguous_")));
    }

    private static JavaFileObject booleanFeature(String name) {
        return JavaFileObjects.forSourceString("com.example.impl." + name, """
                package com.example.impl;

                import com.flagzen.Feature;
                import com.flagzen.FeatureType;

                @Feature(value = "%s", type = FeatureType.BOOLEAN)
                public interface %s {
                }
                """.formatted(name.toLowerCase(), name));
    }

    private static JavaFileObject sugar(String simpleName, String annotation, String implemented) {
        return JavaFileObjects.forSourceString("com.example.impl." + simpleName, """
                package com.example.impl;

                %s
                public class %s implements %s {
                }
                """.formatted(annotation, simpleName, implemented));
    }

    private static JavaFileObject publicFeature() {
        return JavaFileObjects.forSourceString(
                "com.example.api.CheckoutFlow",
                """
                package com.example.api;

                import com.flagzen.Feature;

                @Feature("checkout-flow")
                public interface CheckoutFlow {
                }
                """
        );
    }

    @Test
    void variantInTheUnnamedPackageIsListedByItsSimpleContributionName() {
        JavaFileObject checkoutFlow = JavaFileObjects.forSourceString(
                "CheckoutFlow",
                """
                import com.flagzen.Feature;

                @Feature("checkout-flow")
                public interface CheckoutFlow {
                }
                """
        );

        JavaFileObject variant = JavaFileObjects.forSourceString(
                "ClassicCheckout",
                """
                import com.flagzen.Variant;

                @Variant(value = "CLASSIC", of = CheckoutFlow.class)
                public class ClassicCheckout implements CheckoutFlow {
                }
                """
        );

        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(checkoutFlow, variant);

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedFile(StandardLocation.CLASS_OUTPUT, SERVICE_FILE)
                .contentsAsUtf8String()
                .isEqualTo("ClassicCheckout_CheckoutFlow_FlagZenContribution\n");
    }
}
