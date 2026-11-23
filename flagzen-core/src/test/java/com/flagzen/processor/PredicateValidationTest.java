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
 * A condition predicate is constructed by the feature's generated proxy as
 * {@code new P()} and assigned to a field of the feature type's predicate type. Every
 * predicate that could not be is one compile error on the variant; every predicate that
 * can is accepted, however it inherits its predicate interface.
 */
class PredicateValidationTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static Compilation compile(JavaFileObject... sources) {
        return javac().withProcessors(new FlagZenProcessor()).compile(sources);
    }

    private static JavaFileObject feature(String type) {
        return source("p.F", """
                package p;
                import com.flagzen.*;
                @Feature(value = "f", type = FeatureType.%s, fallback = FallbackStrategy.NOOP)
                public interface F { String go(); }
                """.formatted(type));
    }

    private static JavaFileObject variant(String predicate) {
        return source("p.A", """
                package p;
                import com.flagzen.*;
                @Variant(of = F.class, when = @Condition(matches = %s.class))
                public class A implements F { public String go() { return "A"; } }
                """.formatted(predicate));
    }

    private static DispatchHarness aPredicateInheritingPredicateOfStringFromASuperclass() {
        Compilation compilation = compile(feature("STRING"),
                source("p.Base", """
                        package p;
                        public abstract class Base implements java.util.function.Predicate<String> { }
                        """),
                source("p.StartsWithX", """
                        package p;
                        public class StartsWithX extends Base {
                            public boolean test(String s) { return s.startsWith("x"); }
                        }
                        """),
                variant("StartsWithX"));

        return DispatchHarness.of(compilation);
    }

    @Test
    void aPredicateInheritingPredicateOfStringFromASuperclassDispatchesAValueItAccepts() {
        DispatchHarness harness = aPredicateInheritingPredicateOfStringFromASuperclass();

        assertThat(harness.dispatch("p.F", "go", "x1")).isEqualTo("A");
    }

    @Test
    void aPredicateInheritingPredicateOfStringFromASuperclassLeavesAValueItRejectsToTheNoopFallback() {
        DispatchHarness harness = aPredicateInheritingPredicateOfStringFromASuperclass();

        assertThat(harness.dispatch("p.F", "go", "y")).isNull();
    }

    @ParameterizedTest(name = "{0} feature with {1}")
    @CsvSource(delimiter = '|', value = {
            "STRING  | java.util.function.Predicate<Integer> | Integer | java.util.function.Predicate<java.lang.String>",
            "STRING  | java.util.function.Predicate<Object>  | Object  | java.util.function.Predicate<java.lang.String>",
            "BOOLEAN | java.util.function.Predicate<String>  | String  | java.util.function.Predicate<java.lang.Boolean>",
            "BOOLEAN | java.util.function.IntPredicate       | int     | java.util.function.Predicate<java.lang.Boolean>",
            "INT     | java.util.function.LongPredicate      | long    | java.util.function.IntPredicate"
    })
    void aPredicateOfTheWrongTypeIsOneErrorNamingTheExpectedType(String type, String implemented,
                                                                 String parameter, String expected) {
        Compilation compilation = compile(feature(type),
                source("p.Wrong", """
                        package p;
                        public class Wrong implements %s {
                            public boolean test(%s v) { return true; }
                        }
                        """.formatted(implemented, parameter)),
                variant("Wrong"));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Predicate class p.Wrong must implement " + expected + " for feature type " + type);
    }

    @Test
    void aBooleanFeaturePredicateOfBooleanDispatches() {
        Compilation compilation = compile(feature("BOOLEAN"),
                source("p.IsTrue", """
                        package p;
                        public class IsTrue implements java.util.function.Predicate<Boolean> {
                            public boolean test(Boolean b) { return b; }
                        }
                        """),
                variant("IsTrue"));

        assertThat(DispatchHarness.of(compilation).dispatch("p.F", "go", "true")).isEqualTo("A");
    }

    @Test
    void aNonStaticInnerPredicateIsOneErrorNamingTheClass() {
        Compilation compilation = compile(feature("STRING"),
                source("p.Holder", """
                        package p;
                        public class Holder {
                            public class Inner implements java.util.function.Predicate<String> {
                                public boolean test(String s) { return true; }
                            }
                        }
                        """),
                variant("Holder.Inner"));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Predicate class p.Holder.Inner must be static");
    }

    @Test
    void aPackagePrivatePredicateInAnotherPackageIsOneErrorNamingTheClass() {
        Compilation compilation = compile(feature("STRING"),
                source("q.Hidden", """
                        package q;
                        class Hidden implements java.util.function.Predicate<String> {
                            public boolean test(String s) { return true; }
                        }
                        """),
                source("q.A", """
                        package q;
                        import com.flagzen.*;
                        @Variant(of = p.F.class, when = @Condition(matches = Hidden.class))
                        public class A implements p.F { public String go() { return "A"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Predicate class q.Hidden");
        assertThat(compilation).hadErrorContaining("must be accessible from the feature's package p");
    }

    @Test
    void aPredicateWithAPackagePrivateConstructorInAnotherPackageIsOneError() {
        Compilation compilation = compile(feature("STRING"),
                source("q.Shy", """
                        package q;
                        public class Shy implements java.util.function.Predicate<String> {
                            Shy() { }
                            public boolean test(String s) { return true; }
                        }
                        """),
                source("q.A", """
                        package q;
                        import com.flagzen.*;
                        @Variant(of = p.F.class, when = @Condition(matches = Shy.class))
                        public class A implements p.F { public String go() { return "A"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Predicate class q.Shy");
    }

    @Test
    void aPackagePrivatePredicateInTheFeaturesPackageDispatches() {
        Compilation compilation = compile(feature("STRING"),
                source("p.Local", """
                        package p;
                        class Local implements java.util.function.Predicate<String> {
                            public boolean test(String s) { return s.equals("yes"); }
                        }
                        """),
                variant("Local"));

        assertThat(DispatchHarness.of(compilation).dispatch("p.F", "go", "yes")).isEqualTo("A");
    }

    @Test
    void mutuallyExclusiveMatchesAndNotMatchesIsReportedOnce() {
        Compilation compilation = compile(feature("STRING"),
                source("p.P1", """
                        package p;
                        public class P1 implements java.util.function.Predicate<String> {
                            public boolean test(String s) { return true; }
                        }
                        """),
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class, notMatches = P1.class))
                        public class A implements F { public String go() { return "A"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("mutually exclusive");
    }

    @Test
    void aWrongPredicateIsStillReportedInAModuleThatOnlyContributes() {
        Compilation api = compile(feature("STRING"));
        Compilation compilation = DispatchHarness.compileAgainst(api,
                source("p.Wrong", """
                        package p;
                        public class Wrong implements java.util.function.Predicate<Integer> {
                            public boolean test(Integer v) { return true; }
                        }
                        """),
                variant("Wrong"));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Predicate class p.Wrong must implement");
    }
}
