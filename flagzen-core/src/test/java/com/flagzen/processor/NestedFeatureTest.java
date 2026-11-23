package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A {@code @Feature} interface nested in another type gets a proxy and metadata named
 * after its whole enclosing chain, which both compile and dispatch.
 */
class NestedFeatureTest {

    @Test
    void nestedFeatureCompilesAndDispatches() throws Throwable {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.Features", """
                        package p;
                        import com.flagzen.Feature;
                        import com.flagzen.Variant;
                        public class Features {
                            @Feature("checkout")
                            public interface Checkout { String go(); }
                            @Variant(value = "a", of = Checkout.class)
                            public static class A implements Checkout { public String go() { return "a"; } }
                        }
                        """));

        assertThat(compilation).succeeded();
        assertThat(compilation.generatedSourceFile("p.Features_Checkout_FlagZenProxy")).isPresent();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.Features_Checkout_FlagZenMetadata", "a");
        assertThat(GeneratedFeatures.call(proxy, "go", new Class<?>[0])).isEqualTo("a");
    }

    private static GeneratedFeatures twoNestedFeaturesWithTheSameSimpleNameInOnePackage() throws Throwable {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.X", """
                        package p;
                        import com.flagzen.Feature;
                        import com.flagzen.Variant;
                        public class X {
                            @Feature("x") public interface Flag { String go(); }
                            @Variant(value = "on", of = Flag.class)
                            public static class On implements Flag { public String go() { return "x-on"; } }
                        }
                        """),
                JavaFileObjects.forSourceString("p.Y", """
                        package p;
                        import com.flagzen.Feature;
                        import com.flagzen.Variant;
                        public class Y {
                            @Feature("y") public interface Flag { String go(); }
                            @Variant(value = "on", of = Flag.class)
                            public static class On implements Flag { public String go() { return "y-on"; } }
                        }
                        """));

        assertThat(compilation).succeeded();
        return GeneratedFeatures.of(compilation);
    }

    @Test
    void theFirstOfTwoNestedFeaturesWithTheSameSimpleNameDispatchesItsOwnVariant() throws Throwable {
        GeneratedFeatures generated = twoNestedFeaturesWithTheSameSimpleNameInOnePackage();

        assertThat(GeneratedFeatures.call(generated.proxy("p.X_Flag_FlagZenMetadata", "on"), "go", new Class<?>[0]))
                .isEqualTo("x-on");
    }

    @Test
    void theSecondOfTwoNestedFeaturesWithTheSameSimpleNameDispatchesItsOwnVariant() throws Throwable {
        GeneratedFeatures generated = twoNestedFeaturesWithTheSameSimpleNameInOnePackage();

        assertThat(GeneratedFeatures.call(generated.proxy("p.Y_Flag_FlagZenMetadata", "on"), "go", new Class<?>[0]))
                .isEqualTo("y-on");
    }

    @Test
    void aPrivateNestedFeatureIsACompileErrorNamingIt() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.Features", """
                        package p;
                        import com.flagzen.*;
                        public class Features {
                            @Feature(value = "checkout", fallback = FallbackStrategy.NOOP)
                            private interface Checkout { String go(); }
                            @Variant(value = "a", of = Checkout.class)
                            public static class A implements Checkout { public String go() { return "a"; } }
                            @DefaultVariant(of = Checkout.class)
                            public static class D implements Checkout { public String go() { return "d"; } }
                        }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@Feature Checkout must not be private, nor nested in a private class");
    }

    @Test
    void aFeatureNestedInAPrivateClassIsACompileErrorNamingIt() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.Features", """
                        package p;
                        import com.flagzen.*;
                        public class Features {
                            private static class Hidden {
                                @Feature(value = "checkout", fallback = FallbackStrategy.NOOP)
                                public interface Checkout { String go(); }
                            }
                        }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@Feature Checkout must not be private, nor nested in a private class");
    }
}
