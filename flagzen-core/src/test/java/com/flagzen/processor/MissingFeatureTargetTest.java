package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

/**
 * {@code of} is required on {@code @Variant} and {@code @DefaultVariant}. Without it the
 * annotation used to be ignored in silence: nothing was generated and the class never
 * dispatched. The boolean sugar is exempt, because it infers its feature.
 */
class MissingFeatureTargetTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static final JavaFileObject FEATURE = source("p.F", """
            package p;
            import com.flagzen.*;
            @Feature(value = "f", fallback = FallbackStrategy.NOOP) public interface F { String go(); }
            """);

    private static Compilation compile(JavaFileObject variant) {
        return javac().withProcessors(new FlagZenProcessor()).compile(FEATURE, variant);
    }

    @Test
    void aVariantWithoutOfIsAnErrorNamingTheFeatureToAdd() {
        Compilation compilation = compile(source("p.A", """
                package p;
                import com.flagzen.*;
                @Variant("x")
                public class A implements F { public String go() { return "a"; } }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@Variant on A must name its feature: add of = F.class");
    }

    @Test
    void oneRepeatedVariantWithoutOfIsAnError() {
        Compilation compilation = compile(source("p.A", """
                package p;
                import com.flagzen.*;
                @Variant(value = "x", of = F.class)
                @Variant("y")
                public class A implements F { public String go() { return "a"; } }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@Variant on A must name its feature");
    }

    @Test
    void aDefaultVariantWithoutOfIsAnError() {
        Compilation compilation = compile(source("p.D", """
                package p;
                import com.flagzen.*;
                @DefaultVariant
                public class D implements F { public String go() { return "d"; } }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@DefaultVariant on D must name its feature: add of = F.class");
    }

    @Test
    void aVariantImplementingNoFeatureNamesThePlaceholder() {
        Compilation compilation = compile(source("p.A", """
                package p;
                import com.flagzen.*;
                @Variant("x")
                public class A { }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("add of = <Feature>.class");
    }
}
