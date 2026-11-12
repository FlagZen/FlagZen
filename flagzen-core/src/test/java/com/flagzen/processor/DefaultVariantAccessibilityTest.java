package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The feature's generated metadata constructs its {@code @DefaultVariant} as
 * {@code X::new} in the feature's own package. A default that package cannot reference
 * is one compile error on the default class, not a javac error inside generated code.
 */
class DefaultVariantAccessibilityTest {

    private static final JavaFileObject FEATURE = JavaFileObjects.forSourceString("p.F", """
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

    @Test
    void aPackagePrivateDefaultInAnotherPackageIsOneErrorOnTheDefault() {
        Compilation compilation = compile(JavaFileObjects.forSourceString("q.D", """
                package q;
                import com.flagzen.*;
                @DefaultVariant(of = p.F.class)
                class D implements p.F { public String go() { return "d"; } }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Default variant q.D of feature \"f\" must be accessible"
                + " from the feature's package p");
    }

    @Test
    void aPublicDefaultWithAPackagePrivateConstructorInAnotherPackageIsOneError() {
        Compilation compilation = compile(JavaFileObjects.forSourceString("q.D", """
                package q;
                import com.flagzen.*;
                @DefaultVariant(of = p.F.class)
                public class D implements p.F { D() { } public String go() { return "d"; } }
                """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Default variant q.D of feature \"f\" must be accessible");
    }

    @Test
    void anInaccessibleDefaultOfARequiredConditionFeatureIsNotAlsoReportedAsMissing() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.R", """
                        package p;
                        import com.flagzen.*;
                        @Feature("r") public interface R { String go(); }
                        """),
                JavaFileObjects.forSourceString("p.Any", """
                        package p;
                        public class Any implements java.util.function.Predicate<String> {
                            public boolean test(String s) { return true; }
                        }
                        """),
                JavaFileObjects.forSourceString("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = R.class, when = @Condition(matches = Any.class))
                        public class A implements R { public String go() { return "a"; } }
                        """),
                JavaFileObjects.forSourceString("q.D", """
                        package q;
                        import com.flagzen.*;
                        @DefaultVariant(of = p.R.class)
                        class D implements p.R { public String go() { return "d"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Default variant q.D of feature \"r\" must be accessible");
    }

    @Test
    void aPublicDefaultInAnotherPackageDispatches() {
        Compilation compilation = compile(JavaFileObjects.forSourceString("q.D", """
                package q;
                import com.flagzen.*;
                @DefaultVariant(of = p.F.class)
                public class D implements p.F { public String go() { return "d"; } }
                """));

        assertThat(DispatchHarness.of(compilation).dispatch("p.F", "go", "anything")).isEqualTo("d");
    }

    @Test
    void aPackagePrivateDefaultInTheFeaturesPackageDispatches() {
        Compilation compilation = compile(JavaFileObjects.forSourceString("p.D", """
                package p;
                import com.flagzen.*;
                @DefaultVariant(of = F.class)
                class D implements F { public String go() { return "d"; } }
                """));

        assertThat(DispatchHarness.of(compilation).dispatch("p.F", "go", "anything")).isEqualTo("d");
    }
}
