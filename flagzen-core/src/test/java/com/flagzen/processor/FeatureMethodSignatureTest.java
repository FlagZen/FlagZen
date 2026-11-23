package com.flagzen.processor;

import com.flagzen.FallbackStrategy;
import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import javax.tools.JavaFileObject;
import java.io.IOException;
import java.util.List;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The generated proxy must override every abstract method of the feature interface with
 * the interface's exact signature -- generic and array types, varargs, checked
 * exceptions, inherited methods, generic methods -- and must not override what an
 * interface cannot have overridden (static methods).
 */
class FeatureMethodSignatureTest {

    private static Compilation compile(JavaFileObject... sources) {
        return javac().withProcessors(new FlagZenProcessor()).compile(sources);
    }

    private static JavaFileObject source(String name, String text) {
        return JavaFileObjects.forSourceString(name, text);
    }

    @Test
    void parameterizedParameterAndReturnTypesAreCopiedAndDispatched() throws Throwable {
        Compilation compilation = compile(
                source("p.G", """
                        package p;
                        import com.flagzen.Feature;
                        import java.util.List;
                        @Feature("g")
                        public interface G { List<String> names(List<Integer> ids); }
                        """),
                source("p.GA", """
                        package p;
                        import com.flagzen.Variant;
                        import java.util.List;
                        @Variant(value = "a", of = G.class)
                        public class GA implements G {
                            public List<String> names(List<Integer> ids) { return List.of("a" + ids.size()); }
                        }
                        """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.G_FlagZenMetadata", "a");
        assertThat(GeneratedFeatures.call(proxy, "names", new Class<?>[]{List.class}, List.of(1, 2)))
                .isEqualTo(List.of("a2"));
    }

    @Test
    void arrayAndVarargsSignaturesAreCopiedAndDispatched() throws Throwable {
        Compilation compilation = compile(
                source("p.H", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("h")
                        public interface H { String[] arr(String... xs); }
                        """),
                source("p.HA", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = H.class)
                        public class HA implements H {
                            public String[] arr(String... xs) { return xs; }
                        }
                        """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.H_FlagZenMetadata", "a");
        Object[] args = {new String[]{"x", "y"}};
        assertThat((String[]) GeneratedFeatures.call(proxy, "arr", new Class<?>[]{String[].class}, args))
                .containsExactly("x", "y");
        assertThat(proxy.getClass().getMethod("arr", String[].class).isVarArgs()).isTrue();
    }

    @Test
    void checkedExceptionsAreDeclaredAndPropagated() throws Throwable {
        Compilation compilation = compile(
                source("p.T", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("t")
                        public interface T { void io() throws java.io.IOException; }
                        """),
                source("p.TA", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = T.class)
                        public class TA implements T {
                            public void io() throws java.io.IOException { throw new java.io.IOException("boom"); }
                        }
                        """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.T_FlagZenMetadata", "a");
        assertThatThrownBy(() -> GeneratedFeatures.call(proxy, "io", new Class<?>[0]))
                .isInstanceOf(IOException.class)
                .hasMessage("boom");
    }

    private static Object aSubInterfaceWithAnInheritedMethod() throws Throwable {
        Compilation compilation = compile(
                source("p.Sup", """
                        package p;
                        public interface Sup { String inherited(); }
                        """),
                source("p.Sub", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("sub")
                        public interface Sub extends Sup { String own(); }
                        """),
                source("p.SubA", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = Sub.class)
                        public class SubA implements Sub {
                            public String inherited() { return "inherited-a"; }
                            public String own() { return "own-a"; }
                        }
                        """));

        assertThat(compilation).succeeded();
        return GeneratedFeatures.of(compilation).proxy("p.Sub_FlagZenMetadata", "a");
    }

    @Test
    void aMethodInheritedFromASuperInterfaceIsDispatched() throws Throwable {
        Object proxy = aSubInterfaceWithAnInheritedMethod();

        assertThat(GeneratedFeatures.call(proxy, "inherited", new Class<?>[0])).isEqualTo("inherited-a");
    }

    @Test
    void aMethodDeclaredOnTheSubInterfaceIsDispatched() throws Throwable {
        Object proxy = aSubInterfaceWithAnInheritedMethod();

        assertThat(GeneratedFeatures.call(proxy, "own", new Class<?>[0])).isEqualTo("own-a");
    }

    @Test
    void aMethodDeclaredByTwoSuperInterfacesIsGeneratedOnce() throws Throwable {
        Compilation compilation = compile(
                source("p.Left", """
                        package p;
                        public interface Left { CharSequence name(); }
                        """),
                source("p.Right", """
                        package p;
                        public interface Right { String name(); }
                        """),
                source("p.Both", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("both")
                        public interface Both extends Left, Right { }
                        """),
                source("p.BothA", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = Both.class)
                        public class BothA implements Both {
                            public String name() { return "a"; }
                        }
                        """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.Both_FlagZenMetadata", "a");
        assertThat(GeneratedFeatures.call(proxy, "name", new Class<?>[0])).isEqualTo("a");
    }

    private static Object anOverloadedMethod() throws Throwable {
        Compilation compilation = compile(
                source("p.O", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("o")
                        public interface O { String go(); String go(String who); }
                        """),
                source("p.OA", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = O.class)
                        public class OA implements O {
                            public String go() { return "a"; }
                            public String go(String who) { return "a:" + who; }
                        }
                        """));

        assertThat(compilation).succeeded();
        return GeneratedFeatures.of(compilation).proxy("p.O_FlagZenMetadata", "a");
    }

    @Test
    void theNoArgOverloadIsDispatched() throws Throwable {
        Object proxy = anOverloadedMethod();

        assertThat(GeneratedFeatures.call(proxy, "go", new Class<?>[0])).isEqualTo("a");
    }

    @Test
    void theStringOverloadIsDispatched() throws Throwable {
        Object proxy = anOverloadedMethod();

        assertThat(GeneratedFeatures.call(proxy, "go", new Class<?>[]{String.class}, "x")).isEqualTo("a:x");
    }

    private static Object anInterfaceWithStaticAndDefaultMethods() throws Throwable {
        Compilation compilation = compile(
                source("p.St", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("st")
                        public interface St {
                            String a();
                            static St make() { return null; }
                            default String b() { return "default-b"; }
                        }
                        """),
                source("p.StA", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = St.class)
                        public class StA implements St {
                            public String a() { return "a"; }
                            public String b() { return "variant-b"; }
                        }
                        """));

        assertThat(compilation).succeeded();
        return GeneratedFeatures.of(compilation).proxy("p.St_FlagZenMetadata", "a");
    }

    @Test
    void anAbstractMethodIsDispatchedBesideAStaticInterfaceMethod() throws Throwable {
        Object proxy = anInterfaceWithStaticAndDefaultMethods();

        assertThat(GeneratedFeatures.call(proxy, "a", new Class<?>[0])).isEqualTo("a");
    }

    @Test
    void aDefaultMethodIsDispatchedToTheVariantOverride() throws Throwable {
        Object proxy = anInterfaceWithStaticAndDefaultMethods();

        assertThat(GeneratedFeatures.call(proxy, "b", new Class<?>[0])).isEqualTo("variant-b");
    }

    @Test
    void genericMethodsKeepTheirTypeParameters() throws Throwable {
        Compilation compilation = compile(
                source("p.Gen", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("gen")
                        public interface Gen { <T extends Comparable<T>> T pick(T a, T b); }
                        """),
                source("p.Max", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "max", of = Gen.class)
                        public class Max implements Gen {
                            public <T extends Comparable<T>> T pick(T a, T b) { return a.compareTo(b) >= 0 ? a : b; }
                        }
                        """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.Gen_FlagZenMetadata", "max");
        assertThat(GeneratedFeatures.call(proxy, "pick", new Class<?>[]{Comparable.class, Comparable.class}, 3, 7))
                .isEqualTo(7);
    }

    private static Object anUnmatchedNoopProxy() throws Throwable {
        Compilation compilation = compile(
                source("p.N", """
                        package p;
                        import com.flagzen.FallbackStrategy;
                        import com.flagzen.Feature;
                        import java.util.List;
                        @Feature(value = "n", fallback = FallbackStrategy.NOOP)
                        public interface N {
                            int count();
                            char initial();
                            List<String> names();
                            <T> T pick(T a);
                            void run() throws Exception;
                        }
                        """),
                source("p.NA", """
                        package p;
                        import com.flagzen.Variant;
                        import java.util.List;
                        @Variant(value = "a", of = N.class)
                        public class NA implements N {
                            public int count() { return 1; }
                            public char initial() { return 'a'; }
                            public List<String> names() { return List.of("a"); }
                            public <T> T pick(T a) { return a; }
                            public void run() { }
                        }
                        """));

        assertThat(compilation).succeeded();
        return GeneratedFeatures.of(compilation).proxy("p.N_FlagZenMetadata", "unmatched");
    }

    @Test
    void aNoopFallbackReturnsZeroForAnIntReturnType() throws Throwable {
        Object proxy = anUnmatchedNoopProxy();

        assertThat(GeneratedFeatures.call(proxy, "count", new Class<?>[0])).isEqualTo(0);
    }

    @Test
    void aNoopFallbackReturnsTheNulCharForACharReturnType() throws Throwable {
        Object proxy = anUnmatchedNoopProxy();

        assertThat(GeneratedFeatures.call(proxy, "initial", new Class<?>[0])).isEqualTo('\0');
    }

    @Test
    void aNoopFallbackReturnsNullForAListReturnType() throws Throwable {
        Object proxy = anUnmatchedNoopProxy();

        assertThat(GeneratedFeatures.call(proxy, "names", new Class<?>[0])).isNull();
    }

    @Test
    void aNoopFallbackReturnsNullForAGenericReturnType() throws Throwable {
        Object proxy = anUnmatchedNoopProxy();

        assertThat(GeneratedFeatures.call(proxy, "pick", new Class<?>[]{Object.class}, "x")).isNull();
    }

    @Test
    void aNoopFallbackRunsAVoidMethodWithoutThrowing() throws Throwable {
        Object proxy = anUnmatchedNoopProxy();

        assertThatCode(() -> GeneratedFeatures.call(proxy, "run", new Class<?>[0])).doesNotThrowAnyException();
    }

    @Test
    void genericFeatureInterfacesAreRefusedWithAClearError() {
        Compilation compilation = compile(
                source("p.F", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("f")
                        public interface F<T> { T go(T in); }
                        """),
                source("p.A", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = F.class)
                        public class A implements F<String> { public String go(String s) { return s; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorContaining("@Feature interfaces cannot declare type parameters");
    }

    private static GeneratedFeatures aNoopFeatureWithAParameterNamedLikeTheGeneratedLocal() throws Throwable {
        Compilation compilation = compile(
                source("p.D", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "d", fallback = FallbackStrategy.NOOP)
                        public interface D { String echo(String delegate); void run(int delegate); }
                        """),
                source("p.DA", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = D.class)
                        public class DA implements D {
                            public String echo(String delegate) { return "a:" + delegate; }
                            public void run(int delegate) { }
                        }
                        """));

        assertThat(compilation).succeeded();
        return GeneratedFeatures.of(compilation);
    }

    @Test
    void aNoopParameterNamedLikeTheGeneratedLocalIsDispatchedForAMatchingValue() throws Throwable {
        GeneratedFeatures generated = aNoopFeatureWithAParameterNamedLikeTheGeneratedLocal();

        assertThat(GeneratedFeatures.call(generated.proxy("p.D_FlagZenMetadata", "a"), "echo",
                new Class<?>[]{String.class}, "x")).isEqualTo("a:x");
    }

    @Test
    void aNoopParameterNamedLikeTheGeneratedLocalReturnsNullForAnUnmatchedValue() throws Throwable {
        GeneratedFeatures generated = aNoopFeatureWithAParameterNamedLikeTheGeneratedLocal();

        assertThat(GeneratedFeatures.call(generated.proxy("p.D_FlagZenMetadata", "other"), "echo",
                new Class<?>[]{String.class}, "x")).isNull();
    }

    @ParameterizedTest
    @EnumSource(value = FallbackStrategy.class, names = {"NOOP", "EXCEPTION"})
    void aFeatureMethodNamedLikeTheGeneratedResolverIsDispatched(FallbackStrategy fallback) throws Throwable {
        Compilation compilation = compile(
                source("p.R", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "r", fallback = FallbackStrategy.%s)
                        public interface R { String resolveVariant(); }
                        """.formatted(fallback.name())),
                source("p.RA", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = R.class)
                        public class RA implements R { public String resolveVariant() { return "a"; } }
                        """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.R_FlagZenMetadata", "a");
        assertThat(GeneratedFeatures.call(proxy, "resolveVariant", new Class<?>[0])).isEqualTo("a");
    }
}
