package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ordered DOUBLE dispatch emits non-finite {@code @CloseTo} values and deltas as the
 * {@code Double} constants, and an infinite value matches exactly that infinity.
 */
class NonFiniteCloseToTest {

    private static final String FEATURE = """
            package p;
            import com.flagzen.Feature;
            import com.flagzen.FeatureType;
            @Feature(value = "d", type = FeatureType.DOUBLE)
            public interface D { String go(); }
            """;

    private static String variant(String name, String closeTo, int order) {
        return """
                package p;
                import com.flagzen.CloseTo;
                import com.flagzen.Variant;
                @Variant(doubleValue = %s, of = D.class, order = %d)
                public class %s implements D { public String go() { return "%s"; } }
                """.formatted(closeTo, order, name, name);
    }

    private static GeneratedFeatures infiniteValuesAndDeltas() throws Throwable {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.D", FEATURE),
                JavaFileObjects.forSourceString("p.NegInf",
                        variant("NegInf", "@CloseTo(Double.NEGATIVE_INFINITY)", 0)),
                JavaFileObjects.forSourceString("p.PosInf",
                        variant("PosInf", "@CloseTo(Double.POSITIVE_INFINITY)", 1)),
                JavaFileObjects.forSourceString("p.Anything",
                        variant("Anything", "@CloseTo(value = 1.0, delta = Double.POSITIVE_INFINITY)", 2)));

        assertThat(compilation).succeeded();
        return GeneratedFeatures.of(compilation);
    }

    @Test
    void positiveInfinityDispatchesThePositiveInfinityVariant() throws Throwable {
        GeneratedFeatures generated = infiniteValuesAndDeltas();

        assertThat(GeneratedFeatures.call(generated.proxy("p.D_FlagZenMetadata", "Infinity"), "go", new Class<?>[0]))
                .isEqualTo("PosInf");
    }

    @Test
    void negativeInfinityDispatchesTheNegativeInfinityVariant() throws Throwable {
        GeneratedFeatures generated = infiniteValuesAndDeltas();

        assertThat(GeneratedFeatures.call(generated.proxy("p.D_FlagZenMetadata", "-Infinity"), "go", new Class<?>[0]))
                .isEqualTo("NegInf");
    }

    @Test
    void aFiniteValueDispatchesTheInfiniteDeltaVariant() throws Throwable {
        GeneratedFeatures generated = infiniteValuesAndDeltas();

        assertThat(GeneratedFeatures.call(generated.proxy("p.D_FlagZenMetadata", "5"), "go", new Class<?>[0]))
                .isEqualTo("Anything");
    }

    @Test
    void nanValueOrDeltaIsRefusedAtCompileTime() {
        // NaN cannot be matched consistently across proxy shapes; NaNCloseToTest covers
        // the refusal in detail. This keeps the ordered-dispatch arrangement covered.
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.D", FEATURE),
                JavaFileObjects.forSourceString("p.NotANumber",
                        variant("NotANumber", "@CloseTo(Double.NaN)", 1)),
                JavaFileObjects.forSourceString("p.NanDelta",
                        variant("NanDelta", "@CloseTo(value = 2.0, delta = Double.NaN)", 2)));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(2);
        assertThat(compilation).hadErrorContaining("@CloseTo on variant NotANumber has a NaN value");
        assertThat(compilation).hadErrorContaining("@CloseTo on variant NanDelta has a NaN delta");
    }
}
