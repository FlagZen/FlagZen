package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Generated code references variant, default and predicate classes by their real type,
 * not by a guess from the spelling of their name. Lowercase class names and capitalised
 * package names are legal Java and must compile and dispatch.
 */
class UnconventionalClassNameTest {

    private static final JavaFileObject FEATURE = JavaFileObjects.forSourceString("p.F", """
            package p;
            import com.flagzen.Feature;
            @Feature("f")
            public interface F { String go(); }
            """);

    private static Compilation compile(JavaFileObject... sources) {
        return javac().withProcessors(new FlagZenProcessor()).compile(sources);
    }

    @Test
    void lowercaseTopLevelVariantDispatches() throws Throwable {
        Compilation compilation = compile(FEATURE, JavaFileObjects.forSourceString("p.lower", """
                package p;
                import com.flagzen.Variant;
                @Variant(value = "l", of = F.class)
                public class lower implements F { public String go() { return "lower"; } }
                """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.F_FlagZenMetadata", "l");
        assertThat(GeneratedFeatures.call(proxy, "go", new Class<?>[0])).isEqualTo("lower");
    }

    @Test
    void lowercaseNestedVariantDispatches() throws Throwable {
        Compilation compilation = compile(FEATURE, JavaFileObjects.forSourceString("p.Outer", """
                package p;
                import com.flagzen.Variant;
                public class Outer {
                    @Variant(value = "l", of = F.class)
                    public static class inner implements F { public String go() { return "inner"; } }
                }
                """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("p.F_FlagZenMetadata", "l");
        assertThat(GeneratedFeatures.call(proxy, "go", new Class<?>[0])).isEqualTo("inner");
    }

    @Test
    void variantInACapitalisedPackageDispatches() throws Throwable {
        Compilation compilation = compile(
                JavaFileObjects.forSourceString("Com.Acme.F", """
                        package Com.Acme;
                        import com.flagzen.Feature;
                        @Feature("f")
                        public interface F { String go(); }
                        """),
                JavaFileObjects.forSourceString("Com.Acme.A", """
                        package Com.Acme;
                        import com.flagzen.Variant;
                        @Variant(value = "a", of = F.class)
                        public class A implements F { public String go() { return "a"; } }
                        """));

        assertThat(compilation).succeeded();
        Object proxy = GeneratedFeatures.of(compilation).proxy("Com.Acme.F_FlagZenMetadata", "a");
        assertThat(GeneratedFeatures.call(proxy, "go", new Class<?>[0])).isEqualTo("a");
    }

    private static GeneratedFeatures lowercaseOrderedVariantPredicateAndDefault() throws Throwable {
        Compilation compilation = compile(FEATURE,
                JavaFileObjects.forSourceString("p.lower", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "l", of = F.class, order = 1)
                        public class lower implements F { public String go() { return "lower"; } }
                        """),
                JavaFileObjects.forSourceString("p.startsWithX", """
                        package p;
                        public class startsWithX implements java.util.function.Predicate<String> {
                            public boolean test(String value) { return value.startsWith("x"); }
                        }
                        """),
                JavaFileObjects.forSourceString("p.conditional", """
                        package p;
                        import com.flagzen.Condition;
                        import com.flagzen.Variant;
                        @Variant(when = @Condition(matches = startsWithX.class), of = F.class, order = 2)
                        public class conditional implements F { public String go() { return "conditional"; } }
                        """),
                JavaFileObjects.forSourceString("p.fallback", """
                        package p;
                        import com.flagzen.DefaultVariant;
                        @DefaultVariant(of = F.class)
                        public class fallback implements F { public String go() { return "fallback"; } }
                        """));

        assertThat(compilation).succeeded();
        return GeneratedFeatures.of(compilation);
    }

    @Test
    void aLowercaseOrderedVariantDispatchesItsValue() throws Throwable {
        GeneratedFeatures generated = lowercaseOrderedVariantPredicateAndDefault();

        assertThat(GeneratedFeatures.call(generated.proxy("p.F_FlagZenMetadata", "l"), "go", new Class<?>[0]))
                .isEqualTo("lower");
    }

    @Test
    void aLowercasePredicateDispatchesItsConditionalVariant() throws Throwable {
        GeneratedFeatures generated = lowercaseOrderedVariantPredicateAndDefault();

        assertThat(GeneratedFeatures.call(generated.proxy("p.F_FlagZenMetadata", "xyz"), "go", new Class<?>[0]))
                .isEqualTo("conditional");
    }

    @Test
    void aLowercaseDefaultDispatchesWhenNothingElseMatches() throws Throwable {
        GeneratedFeatures generated = lowercaseOrderedVariantPredicateAndDefault();

        assertThat(GeneratedFeatures.call(generated.proxy("p.F_FlagZenMetadata", "other"), "go", new Class<?>[0]))
                .isEqualTo("fallback");
    }
}
