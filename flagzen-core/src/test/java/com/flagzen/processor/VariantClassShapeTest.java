package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A variant class is instantiated through a generated {@code X::new}. A class that
 * cannot be constructed that way must be refused up front, with one error on the
 * annotated class, instead of failing as javac errors inside generated files.
 */
class VariantClassShapeTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static final JavaFileObject FEATURE = source("p.F", """
            package p;
            import com.flagzen.*;
            @Feature(value = "f", fallback = FallbackStrategy.NOOP) public interface F { String go(); }
            """);

    private static Compilation compile(JavaFileObject... sources) {
        JavaFileObject[] all = new JavaFileObject[sources.length + 1];
        all[0] = FEATURE;
        System.arraycopy(sources, 0, all, 1, sources.length);
        return javac().withProcessors(new FlagZenProcessor()).compile(all);
    }

    @ParameterizedTest(name = "{0}")
    @CsvSource(delimiter = '|', value = {
            "abstract class   | p.Abs    | @Variant(value = \"x\", of = F.class) public abstract class Abs implements F { }"
                    + "| must not be abstract",
            "enum             | p.E      | @Variant(value = \"x\", of = F.class) public enum E implements F { X;"
                    + " public String go() { return \"e\"; } }"
                    + "| must be a class or record",
            "interface        | p.I      | @Variant(value = \"x\", of = F.class) public interface I extends F { }"
                    + "| must be a class or record",
            "no no-arg ctor   | p.NoCtor | @Variant(value = \"x\", of = F.class) public class NoCtor implements F {"
                    + " public NoCtor(int x) { } public String go() { return \"n\"; } }"
                    + "| must have a non-private no-arg constructor",
            "private ctor     | p.Priv   | @Variant(value = \"x\", of = F.class) public class Priv implements F {"
                    + " private Priv() { } public String go() { return \"n\"; } }"
                    + "| must have a non-private no-arg constructor",
            "checked ctor     | p.Thr    | @Variant(value = \"x\", of = F.class) public class Thr implements F {"
                    + " public Thr() throws Exception { } public String go() { return \"t\"; } }"
                    + "| must not declare the checked exception java.lang.Exception on its no-arg constructor",
            "checked default  | p.Thr    | @DefaultVariant(of = F.class) public class Thr implements F {"
                    + " public Thr() throws java.io.IOException { } public String go() { return \"t\"; } }"
                    + "| must not declare the checked exception java.io.IOException on its no-arg constructor",
            "default variant  | p.Abs   | @DefaultVariant(of = F.class) public abstract class Abs implements F { }"
                    + "| must not be abstract",
            "boolean sugar    | p.Abs    | @WhenTrue(of = B.class) public abstract class Abs implements B { }"
                    + "| must not be abstract"
    })
    void aTopLevelClassThatCannotBeConstructedIsOneErrorOnTheClass(String label, String name, String body,
                                                                  String expected) {
        JavaFileObject booleanFeature = source("p.B", """
                package p;
                import com.flagzen.*;
                @Feature(value = "b", type = FeatureType.BOOLEAN, fallback = FallbackStrategy.NOOP)
                public interface B { String go(); }
                """);
        Compilation compilation = compile(booleanFeature,
                source(name, "package p;\nimport com.flagzen.*;\n" + body.trim() + "\n"));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining(expected);
        assertThat(compilation).hadErrorContaining(name.substring(2));
    }

    @Test
    void aNonStaticInnerClassIsOneErrorOnTheClass() {
        Compilation compilation = compile(source("p.Holder", """
                package p;
                import com.flagzen.*;
                public class Holder {
                    @Variant(value = "inner", of = F.class)
                    public class Inner implements F { public String go() { return "i"; } }
                }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Inner must be static");
    }

    @Test
    void aPrivateNestedClassIsOneErrorOnTheClass() {
        Compilation compilation = compile(source("p.Holder", """
                package p;
                import com.flagzen.*;
                public class Holder {
                    @Variant(value = "priv", of = F.class)
                    private static class Priv implements F { public String go() { return "p"; } }
                }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Priv must not be private");
    }

    @Test
    void aClassNestedInAPrivateClassIsOneErrorOnTheClass() {
        Compilation compilation = compile(source("p.Holder", """
                package p;
                import com.flagzen.*;
                public class Holder {
                    private static class Hidden {
                        @Variant(value = "x", of = F.class)
                        static class Inner implements F { public String go() { return "i"; } }
                    }
                }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("must not be private");
    }

    @Test
    void aRecordVariantStillDispatches() {
        Compilation compilation = compile(source("p.R", """
                package p;
                import com.flagzen.*;
                @Variant(value = "x", of = F.class)
                public record R() implements F { public String go() { return "r"; } }
                """));

        assertThat(DispatchHarness.of(compilation).dispatch("p.F", "go", "x")).isEqualTo("r");
    }

    @Test
    void aConstructorDeclaringOnlyUncheckedExceptionsStillDispatches() {
        Compilation compilation = compile(source("p.U", """
                package p;
                import com.flagzen.*;
                @Variant(value = "x", of = F.class)
                public class U implements F {
                    public U() throws IllegalStateException, AssertionError { }
                    public String go() { return "u"; }
                }
                """));

        assertThat(DispatchHarness.of(compilation).dispatch("p.F", "go", "x")).isEqualTo("u");
    }

    @Test
    void aPublicVariantWithAPackagePrivateConstructorInAnotherPackageDispatches() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                source("api.G", """
                        package api;
                        import com.flagzen.Feature;
                        @Feature("g") public interface G { String go(); }
                        """),
                source("impl.V", """
                        package impl;
                        import com.flagzen.Variant;
                        import api.G;
                        @Variant(value = "x", of = G.class)
                        public class V implements G { V() { } public String go() { return "v"; } }
                        """));

        assertThat(DispatchHarness.of(compilation).dispatch("api.G", "go", "x")).isEqualTo("v");
    }
}
