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
 * A NaN {@code @CloseTo} value or delta can never be matched consistently: the value map
 * matches a flag spelled "NaN" while ordered dispatch, which compares distances, never
 * does. It is refused at compile time instead of dispatching differently by proxy shape.
 */
class NaNCloseToTest {

    private static JavaFileObject feature() {
        return JavaFileObjects.forSourceString("p.F", """
                package p;
                import com.flagzen.*;
                @Feature(value = "f", type = FeatureType.DOUBLE, fallback = FallbackStrategy.NOOP)
                public interface F { String go(); }
                """);
    }

    private static JavaFileObject variant(String closeTo) {
        return JavaFileObjects.forSourceString("p.A", """
                package p;
                import com.flagzen.*;
                @Variant(doubleValue = %s, of = F.class)
                public class A implements F { public String go() { return "a"; } }
                """.formatted(closeTo));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "@CloseTo(Double.NaN)",
            "@CloseTo(value = 0.0 / 0.0)",
            "@CloseTo(value = 1.0, delta = Double.NaN)"
    })
    void aNaNValueOrDeltaIsACompileErrorOnTheVariant(String closeTo) {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor())
                .compile(feature(), variant(closeTo));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@CloseTo on variant A");
        assertThat(compilation).hadErrorContaining("NaN");
    }

    @Test
    void aNaNValueIsRefusedInAModuleThatOnlyContributes() {
        Compilation api = javac().withProcessors(new FlagZenProcessor()).compile(feature());
        Compilation compilation = DispatchHarness.compileAgainst(api, variant("@CloseTo(Double.NaN)"));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@CloseTo on variant A");
    }

    @Test
    void anInfiniteValueIsStillAccepted() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor())
                .compile(feature(), variant("@CloseTo(Double.POSITIVE_INFINITY)"));

        assertThat(compilation).succeeded();
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "@CloseTo(value = 1.0, delta = -0.1)",
            "@CloseTo(value = 1.0, delta = Double.NEGATIVE_INFINITY)"
    })
    void aNegativeDeltaIsACompileErrorOnTheVariant(String closeTo) {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor())
                .compile(feature(), variant(closeTo));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@CloseTo on variant A has a negative delta");
    }

    @Test
    void aNegativeDeltaIsRefusedInAModuleThatOnlyContributes() {
        Compilation api = javac().withProcessors(new FlagZenProcessor()).compile(feature());
        Compilation compilation = DispatchHarness.compileAgainst(api,
                variant("@CloseTo(value = 1.0, delta = -1.0)"));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@CloseTo on variant A has a negative delta");
    }

    @Test
    void aZeroDeltaIsStillAccepted() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor())
                .compile(feature(), variant("@CloseTo(value = 1.0, delta = 0.0)"));

        assertThat(compilation).succeeded();
    }
}
