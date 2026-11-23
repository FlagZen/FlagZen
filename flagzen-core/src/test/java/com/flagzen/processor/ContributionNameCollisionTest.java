package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Two different (variant, feature) pairs must never share one generated contribution
 * class. Before 2.0.0 shipped, the name flattened every '.' to '_', so {@code A_B.C} and
 * {@code A.B_C} -- or variant {@code Foo} of feature {@code Bar_Baz} and variant
 * {@code Foo_Bar} of feature {@code Baz} -- produced one class, and the second pair was
 * silently merged into the first: wrong dispatch, dropped variants, false startup refusal.
 */
class ContributionNameCollisionTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static Compilation compile(JavaFileObject... sources) {
        return javac().withProcessors(new FlagZenProcessor()).compile(sources);
    }

    private static final JavaFileObject FEATURE_F = source("p.F", """
            package p;
            import com.flagzen.Feature;
            @Feature("f") public interface F { String go(); }
            """);

    private static Compilation apiModule() {
        return compile(
                source("api.Baz", """
                        package api;
                        import com.flagzen.Feature;
                        @Feature("baz") public interface Baz { String go(); }
                        """),
                source("api.Bar_Baz", """
                        package api;
                        import com.flagzen.Feature;
                        @Feature("bb") public interface Bar_Baz { String go(); }
                        """));
    }

    private static DispatchHarness nestedNamesThatFlattenAlike() {
        Compilation compilation = compile(FEATURE_F,
                source("p.A_B", """
                        package p;
                        import com.flagzen.Variant;
                        public class A_B {
                            @Variant(value = "x", of = F.class)
                            public static class C implements F { public String go() { return "A_B.C"; } }
                        }
                        """),
                source("p.A", """
                        package p;
                        import com.flagzen.Variant;
                        public class A {
                            @Variant(value = "y", of = F.class)
                            public static class B_C implements F { public String go() { return "A.B_C"; } }
                        }
                        """));

        return DispatchHarness.of(compilation);
    }

    @Test
    void nestedNamesThatFlattenAlikeDispatchTheFirstValueToItsOwnClass() {
        DispatchHarness harness = nestedNamesThatFlattenAlike();

        assertThat(harness.dispatch("p.F", "go", "x")).isEqualTo("A_B.C");
    }

    @Test
    void nestedNamesThatFlattenAlikeDispatchTheSecondValueToItsOwnClass() {
        DispatchHarness harness = nestedNamesThatFlattenAlike();

        assertThat(harness.dispatch("p.F", "go", "y")).isEqualTo("A.B_C");
    }

    private static DispatchHarness variantAndFeatureNamesThatFlattenAlike() {
        Compilation api = apiModule();
        Compilation compilation = DispatchHarness.compileAgainst(api,
                source("impl.Foo", """
                        package impl;
                        import com.flagzen.Variant;
                        import api.Bar_Baz;
                        @Variant(value = "x", of = Bar_Baz.class)
                        public class Foo implements Bar_Baz { public String go() { return "Foo"; } }
                        """),
                source("impl.Foo_Bar", """
                        package impl;
                        import com.flagzen.Variant;
                        import api.Baz;
                        @Variant(value = "x", of = Baz.class)
                        public class Foo_Bar implements Baz { public String go() { return "Foo_Bar"; } }
                        """));

        return DispatchHarness.of(api, compilation);
    }

    @Test
    void variantAndFeatureNamesThatFlattenAlikeDispatchTheFirstFeatureToItsOwnVariant() {
        DispatchHarness harness = variantAndFeatureNamesThatFlattenAlike();

        assertThat(harness.dispatch("api.Baz", "go", "x")).isEqualTo("Foo_Bar");
    }

    @Test
    void variantAndFeatureNamesThatFlattenAlikeDispatchTheSecondFeatureToItsOwnVariant() {
        DispatchHarness harness = variantAndFeatureNamesThatFlattenAlike();

        assertThat(harness.dispatch("api.Bar_Baz", "go", "x")).isEqualTo("Foo");
    }

    private static DispatchHarness oneClassContributingToTwoFeaturesWithTheSameSimpleName() {
        Compilation api = compile(
                source("a.Flags", """
                        package a;
                        import com.flagzen.Feature;
                        @Feature("a-flags") public interface Flags { String a(); }
                        """),
                source("b.Flags", """
                        package b;
                        import com.flagzen.Feature;
                        @Feature("b-flags") public interface Flags { String b(); }
                        """));
        Compilation compilation = DispatchHarness.compileAgainst(api,
                source("impl.Both", """
                        package impl;
                        import com.flagzen.Variant;
                        @Variant(value = "x", of = a.Flags.class)
                        @Variant(value = "y", of = b.Flags.class)
                        public class Both implements a.Flags, b.Flags {
                            public String a() { return "both-a"; }
                            public String b() { return "both-b"; }
                        }
                        """));

        return DispatchHarness.of(api, compilation);
    }

    @Test
    void oneClassContributingToTwoFeaturesWithTheSameSimpleNameDispatchesTheFirstFeature() {
        DispatchHarness harness = oneClassContributingToTwoFeaturesWithTheSameSimpleName();

        assertThat(harness.dispatch("a.Flags", "a", "x")).isEqualTo("both-a");
    }

    @Test
    void oneClassContributingToTwoFeaturesWithTheSameSimpleNameDispatchesTheSecondFeature() {
        DispatchHarness harness = oneClassContributingToTwoFeaturesWithTheSameSimpleName();

        assertThat(harness.dispatch("b.Flags", "b", "y")).isEqualTo("both-b");
    }

    @Test
    void namesWithoutUnderscoresKeepTheirGeneratedName() {
        Compilation compilation = compile(FEATURE_F,
                source("p.Outer", """
                        package p;
                        import com.flagzen.Variant;
                        public class Outer {
                            @Variant(value = "x", of = F.class)
                            public static class Inner implements F { public String go() { return "i"; } }
                        }
                        """));

        assertThat(compilation).succeeded();
        assertThat(compilation).generatedSourceFile("p.Outer_Inner_p_F_FlagZenContribution");
    }

    @Test
    void aTopLevelFeatureWithAnUnderscoreKeepsItsGeneratedNames() {
        Compilation compilation = compile(apiModule().sourceFiles().toArray(new JavaFileObject[0]));

        assertThat(compilation).succeeded();
        assertThat(compilation).generatedSourceFile("api.Bar_Baz_FlagZenProxy");
        assertThat(compilation).generatedSourceFile("api.Bar_Baz_FlagZenMetadata");
    }

    @Test
    void aCollisionTheEncodingCannotSeparateIsACompileErrorNamingBothPairs() {
        // Segments may start or end with '_', so "A_" + "B" and "A" + "_B" still meet.
        // Cross-module, so only contributions are generated for these variants.
        Compilation compilation = DispatchHarness.compileAgainst(compile(FEATURE_F),
                source("p.A_", """
                        package p;
                        import com.flagzen.Variant;
                        public class A_ {
                            @Variant(value = "x", of = F.class)
                            public static class B implements F { public String go() { return "1"; } }
                        }
                        """),
                source("p.A", """
                        package p;
                        import com.flagzen.Variant;
                        public class A {
                            @Variant(value = "y", of = F.class)
                            public static class _B implements F { public String go() { return "2"; } }
                        }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorContaining("p.A_.B");
        assertThat(compilation).hadErrorContaining("p.A._B");
        assertThat(compilation).hadErrorContaining("same generated contribution class");
    }

    private static DispatchHarness defaultContributionsWhoseNamesFlattenAlike() {
        Compilation api = apiModule();
        Compilation compilation = DispatchHarness.compileAgainst(api,
                source("impl.Foo", """
                        package impl;
                        import com.flagzen.DefaultVariant;
                        import api.Bar_Baz;
                        @DefaultVariant(of = Bar_Baz.class)
                        public class Foo implements Bar_Baz { public String go() { return "Foo"; } }
                        """),
                source("impl.Foo_Bar", """
                        package impl;
                        import com.flagzen.DefaultVariant;
                        import api.Baz;
                        @DefaultVariant(of = Baz.class)
                        public class Foo_Bar implements Baz { public String go() { return "Foo_Bar"; } }
                        """));

        return DispatchHarness.of(api, compilation);
    }

    @Test
    void defaultContributionsWhoseNamesFlattenAlikeKeepTheFirstFeatureDefaultApart() {
        DispatchHarness harness = defaultContributionsWhoseNamesFlattenAlike();

        assertThat(harness.dispatch("api.Baz", "go", "anything")).isEqualTo("Foo_Bar");
    }

    @Test
    void defaultContributionsWhoseNamesFlattenAlikeKeepTheSecondFeatureDefaultApart() {
        DispatchHarness harness = defaultContributionsWhoseNamesFlattenAlike();

        assertThat(harness.dispatch("api.Bar_Baz", "go", "anything")).isEqualTo("Foo");
    }
}
