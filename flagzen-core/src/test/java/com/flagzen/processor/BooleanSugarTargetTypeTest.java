package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

/**
 * {@code @WhenTrue} and {@code @WhenFalse} bind a variant to {@code "true"} or
 * {@code "false"}, which only a BOOLEAN feature can dispatch on. On any other feature
 * type they must be a compile error, not a runtime {@code NumberFormatException} (INT)
 * or a variant silently bound to the string {@code "true"} (STRING).
 */
class BooleanSugarTargetTypeTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static JavaFileObject feature(String type) {
        return source("p.F", """
                package p;
                import com.flagzen.*;
                @Feature(value = "f", type = FeatureType.%s, fallback = FallbackStrategy.NOOP)
                public interface F { String go(); }
                """.formatted(type));
    }

    private static JavaFileObject sugarVariant(String annotation) {
        return source("p.A", """
                package p;
                import com.flagzen.*;
                %s
                public class A implements F { public String go() { return "a"; } }
                """.formatted(annotation));
    }

    @ParameterizedTest
    @CsvSource({
            "INT, @WhenTrue(of = F.class), @WhenTrue",
            "STRING, @WhenTrue(of = F.class), @WhenTrue",
            "LONG, @WhenFalse(of = F.class), @WhenFalse",
            "DOUBLE, @WhenTrue, @WhenTrue",
            "STRING, @WhenFalse, @WhenFalse"
    })
    void sugarOnANonBooleanFeatureIsACompileError(String type, String annotation, String name) {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor())
                .compile(feature(type), sugarVariant(annotation));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining(
                name + " on A targets feature \"f\", which is " + type + "; " + name
                        + " applies only to a BOOLEAN feature");
    }

    @Test
    void sugarOnANonBooleanFeatureFromAnotherModuleIsACompileError() {
        Compilation api = javac().withProcessors(new FlagZenProcessor()).compile(feature("INT"));
        Compilation compilation = DispatchHarness.compileAgainst(api, sugarVariant("@WhenTrue(of = F.class)"));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@WhenTrue on A targets feature \"f\", which is INT");
    }
}
