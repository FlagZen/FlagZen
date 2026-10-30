package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A condition-only {@code @Variant} carries no value. It must not be given a placeholder
 * key: two of them on one feature are not duplicates, and neither belongs in the
 * feature's value-keyed metadata maps or in its declared-value checks.
 */
class ConditionOnlyVariantTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static Compilation compile(JavaFileObject... sources) {
        return javac().withProcessors(new FlagZenProcessor()).compile(sources);
    }

    private static JavaFileObject stringPredicate(String name, String prefix) {
        return source("p." + name, """
                package p;
                public class %s implements java.util.function.Predicate<String> {
                    public boolean test(String s) { return s.startsWith("%s"); }
                }
                """.formatted(name, prefix));
    }

    @Test
    void twoConditionOnlyVariantsOnOneFeatureEachDispatchTheirOwnMatch() {
        Compilation compilation = compile(
                source("p.F", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("f") public interface F { String go(); }
                        """),
                stringPredicate("P1", "x"),
                stringPredicate("P2", "y"),
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class), order = 1)
                        public class A implements F { public String go() { return "a"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P2.class), order = 2)
                        public class B implements F { public String go() { return "b"; } }
                        """));

        DispatchHarness harness = DispatchHarness.of(compilation);
        assertThat(harness.dispatch("p.F", "go", "x1")).isEqualTo("a");
        assertThat(harness.dispatch("p.F", "go", "y1")).isEqualTo("b");
        assertThat(compilation)
                .generatedSourceFile("p.F_FlagZenMetadata")
                .contentsAsUtf8String()
                .doesNotContain("\"\"");
    }

    @Test
    void twoConditionOnlyVariantsOnAnIntFeatureAreNotDuplicates() {
        Compilation compilation = compile(
                source("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", type = FeatureType.INT) public interface F { String go(); }
                        """),
                source("p.Low", """
                        package p;
                        public class Low implements java.util.function.IntPredicate {
                            public boolean test(int v) { return v < 10; }
                        }
                        """),
                source("p.High", """
                        package p;
                        public class High implements java.util.function.IntPredicate {
                            public boolean test(int v) { return v >= 10; }
                        }
                        """),
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = Low.class), order = 1)
                        public class A implements F { public String go() { return "low"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = High.class), order = 2)
                        public class B implements F { public String go() { return "high"; } }
                        """));

        DispatchHarness harness = DispatchHarness.of(compilation);
        assertThat(harness.dispatch("p.F", "go", "3")).isEqualTo("low");
        assertThat(harness.dispatch("p.F", "go", "30")).isEqualTo("high");
        assertThat(compilation)
                .generatedSourceFile("p.F_FlagZenMetadata")
                .contentsAsUtf8String()
                .doesNotContain(String.valueOf(Integer.MIN_VALUE));
    }

    @Test
    void aConditionOnlyVariantIsNotJudgedAgainstTheVariantEnum() {
        Compilation compilation = compile(
                source("p.F", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("f") public interface F {
                            String go();
                            enum Variant { PLAIN }
                        }
                        """),
                stringPredicate("P1", "x"),
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class), order = 1)
                        public class A implements F { public String go() { return "a"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(value = "PLAIN", of = F.class, order = 2)
                        public class B implements F { public String go() { return "b"; } }
                        """));

        DispatchHarness harness = DispatchHarness.of(compilation);
        assertThat(harness.dispatch("p.F", "go", "x1")).isEqualTo("a");
        assertThat(harness.dispatch("p.F", "go", "PLAIN")).isEqualTo("b");
    }
}
