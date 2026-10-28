package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

/**
 * Unit test: unused-variant compile warnings (ADR-029, US-6).
 * Warn iff a Variant enum value has no @Variant implementation AND no @DefaultVariant
 * exists AND fallback != REQUIRED. Suppression via @SuppressWarnings("flagzen:unused-variant")
 * or -Aflagzen.warn.unusedVariant=off. REQUIRED semantics untouched (still an error).
 * Port-to-port: Java compiler (driving port) -> FlagZenProcessor -> compilation diagnostics.
 * Test Budget: 6 behaviors x 2 = 12 max. Using 7 test executions (6 methods, 1 parameterized x2).
 */
class UnusedVariantWarningTest {

    private static final String EXPECTED_WARNING =
            "[flagzen] CheckoutFlow.Variant.PREMIUM has no @Variant implementation "
                    + "(implemented: CLASSIC, STREAMLINED)";
    private static final String FLAGZEN_MARKER = "[flagzen]";

    @ParameterizedTest
    @ValueSource(strings = {"NOOP", "EXCEPTION"})
    void warnsWithExactMessageWhenEnumValueHasNoImplementationAndFallbackIsNotRequired(
            String fallback) {
        Compilation compilation = compile(
                featureSource(fallback, ""),
                variantSource("ClassicCheckout", "CLASSIC"),
                variantSource("StreamlinedCheckout", "STREAMLINED"));

        assertThat(compilation).succeeded();
        assertThat(compilation).hadWarningContaining(EXPECTED_WARNING);
    }

    @Test
    void staysSilentWhenEveryEnumValueHasAnImplementation() {
        Compilation compilation = compile(
                featureSource("NOOP", ""),
                variantSource("ClassicCheckout", "CLASSIC"),
                variantSource("StreamlinedCheckout", "STREAMLINED"),
                variantSource("PremiumCheckout", "PREMIUM"));

        assertThat(compilation).succeeded();
        assertNoFlagzenWarning(compilation);
    }

    @Test
    void staysSilentWhenADefaultVariantCoversUnimplementedValues() {
        JavaFileObject defaultVariant = JavaFileObjects.forSourceString(
                "com.example.FallbackCheckout",
                """
                package com.example;

                import com.flagzen.DefaultVariant;

                @DefaultVariant(of = CheckoutFlow.class)
                public class FallbackCheckout implements CheckoutFlow {
                }
                """
        );
        Compilation compilation = compile(
                featureSource("NOOP", ""),
                variantSource("ClassicCheckout", "CLASSIC"),
                variantSource("StreamlinedCheckout", "STREAMLINED"),
                defaultVariant);

        assertThat(compilation).succeeded();
        assertNoFlagzenWarning(compilation);
    }

    @Test
    void keepsRequiredFallbackAsAnErrorWithoutAnyFlagzenWarning() {
        Compilation compilation = compile(
                featureSource("REQUIRED", ""),
                variantSource("ClassicCheckout", "CLASSIC"),
                variantSource("StreamlinedCheckout", "STREAMLINED"));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorContaining("REQUIRED");
        assertThat(compilation).hadErrorContaining("PREMIUM");
        assertThat(compilation).hadErrorContaining("has no implementation");
        assertNoFlagzenWarning(compilation);
    }

    @Test
    void suppressesTheWarningWithSuppressWarningsOnTheFeatureInterface() {
        Compilation compilation = compile(
                featureSource("NOOP", "@SuppressWarnings(\"flagzen:unused-variant\")\n"),
                variantSource("ClassicCheckout", "CLASSIC"),
                variantSource("StreamlinedCheckout", "STREAMLINED"));

        assertThat(compilation).succeeded();
        assertNoFlagzenWarning(compilation);
    }

    @Test
    void suppressesTheWarningWithTheProcessorOption() {
        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .withOptions("-Aflagzen.warn.unusedVariant=off")
                .compile(
                        featureSource("NOOP", ""),
                        variantSource("ClassicCheckout", "CLASSIC"),
                        variantSource("StreamlinedCheckout", "STREAMLINED"));

        assertThat(compilation).succeeded();
        assertNoFlagzenWarning(compilation);
    }

    private Compilation compile(JavaFileObject... sources) {
        return javac()
                .withProcessors(new FlagZenProcessor())
                .compile(sources);
    }

    private JavaFileObject featureSource(String fallback, String extraAnnotation) {
        return JavaFileObjects.forSourceString(
                "com.example.CheckoutFlow",
                """
                package com.example;

                import com.flagzen.Feature;
                import com.flagzen.FallbackStrategy;

                %s@Feature(value = "checkout-flow", fallback = FallbackStrategy.%s)
                public interface CheckoutFlow {
                    enum Variant { CLASSIC, STREAMLINED, PREMIUM }
                }
                """.formatted(extraAnnotation, fallback)
        );
    }

    private JavaFileObject variantSource(String className, String value) {
        return JavaFileObjects.forSourceString(
                "com.example." + className,
                """
                package com.example;

                import com.flagzen.Variant;

                @Variant(value = "%s", of = CheckoutFlow.class)
                public class %s implements CheckoutFlow {
                }
                """.formatted(value, className)
        );
    }

    private void assertNoFlagzenWarning(Compilation compilation) {
        org.assertj.core.api.Assertions.assertThat(compilation.warnings())
                .noneMatch(warning -> warning.getMessage(null).contains(FLAGZEN_MARKER));
    }
}
