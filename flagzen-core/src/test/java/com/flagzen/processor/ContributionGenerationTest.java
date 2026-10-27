package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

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
