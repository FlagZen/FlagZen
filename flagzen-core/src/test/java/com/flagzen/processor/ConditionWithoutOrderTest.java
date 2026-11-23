package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A {@code when} condition is never silently ignored. A feature with any condition
 * dispatches in order; {@code order} is required on every variant when the feature mixes
 * exact matches and conditions -- the documented rule -- and optional otherwise.
 */
class ConditionWithoutOrderTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static Compilation compile(JavaFileObject... sources) {
        return javac().withProcessors(new FlagZenProcessor()).compile(sources);
    }

    private static final JavaFileObject NOOP_FEATURE = source("p.F", """
            package p;
            import com.flagzen.*;
            @Feature(value = "f", fallback = FallbackStrategy.NOOP) public interface F { String go(); }
            """);

    private static final JavaFileObject STARTS_WITH_X = source("p.P1", """
            package p;
            public class P1 implements java.util.function.Predicate<String> {
                public boolean test(String s) { return s.startsWith("x"); }
            }
            """);

    private static DispatchHarness aSingleConditionOnlyVariantWithoutOrder() {
        Compilation compilation = compile(NOOP_FEATURE, STARTS_WITH_X,
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class))
                        public class A implements F { public String go() { return "A"; } }
                        """));

        return DispatchHarness.of(compilation);
    }

    @Test
    void aSingleConditionOnlyVariantWithoutOrderDispatchesAValueItsPredicateAccepts() {
        DispatchHarness harness = aSingleConditionOnlyVariantWithoutOrder();

        assertThat(harness.dispatch("p.F", "go", "x1")).isEqualTo("A");
    }

    @Test
    void aSingleConditionOnlyVariantWithoutOrderLeavesAValueItsPredicateRejectsToTheNoopFallback() {
        DispatchHarness harness = aSingleConditionOnlyVariantWithoutOrder();

        assertThat(harness.dispatch("p.F", "go", "other")).isNull();
    }

    private static DispatchHarness aValueAndConditionVariantWithoutOrder() {
        Compilation compilation = compile(NOOP_FEATURE, STARTS_WITH_X,
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(value = "plain", of = F.class, when = @Condition(notMatches = P1.class))
                        public class A implements F { public String go() { return "A"; } }
                        """));

        return DispatchHarness.of(compilation);
    }

    @Test
    void aValueAndConditionVariantWithoutOrderDispatchesAValueItsConditionAccepts() {
        DispatchHarness harness = aValueAndConditionVariantWithoutOrder();

        assertThat(harness.dispatch("p.F", "go", "anything")).isEqualTo("A");
    }

    @Test
    void aValueAndConditionVariantWithoutOrderLeavesAValueItsConditionRejectsToTheNoopFallback() {
        DispatchHarness harness = aValueAndConditionVariantWithoutOrder();

        assertThat(harness.dispatch("p.F", "go", "x1")).isNull();
    }

    @Test
    void mixingExactMatchesAndConditionsWithoutOrderIsAnErrorNamingEachVariant() {
        Compilation compilation = compile(NOOP_FEATURE, STARTS_WITH_X,
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class))
                        public class A implements F { public String go() { return "A"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(value = "plain", of = F.class)
                        public class B implements F { public String go() { return "B"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(2);
        assertThat(compilation).hadErrorContaining("Variant p.A of feature \"f\" declares no order");
        assertThat(compilation).hadErrorContaining("Variant p.B of feature \"f\" declares no order");
    }

    @Test
    void anExactMatchWithoutOrderNextToAnOrderedConditionIsAnError() {
        Compilation compilation = compile(NOOP_FEATURE, STARTS_WITH_X,
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class), order = 1)
                        public class A implements F { public String go() { return "A"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(value = "plain", of = F.class)
                        public class B implements F { public String go() { return "B"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Variant p.B of feature \"f\" declares no order");
    }

    private static DispatchHarness anExactMatchAndAConditionWithOrder() {
        Compilation compilation = compile(NOOP_FEATURE, STARTS_WITH_X,
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class), order = 2)
                        public class A implements F { public String go() { return "A"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(value = "xplain", of = F.class, order = 1)
                        public class B implements F { public String go() { return "B"; } }
                        """));

        return DispatchHarness.of(compilation);
    }

    @Test
    void aValueMatchingTheExactMatchAndTheConditionDispatchesTheLowerOrder() {
        DispatchHarness harness = anExactMatchAndAConditionWithOrder();

        assertThat(harness.dispatch("p.F", "go", "xplain")).isEqualTo("B");
    }

    @Test
    void aValueMatchingOnlyTheConditionDispatchesTheCondition() {
        DispatchHarness harness = anExactMatchAndAConditionWithOrder();

        assertThat(harness.dispatch("p.F", "go", "x1")).isEqualTo("A");
    }

    private static final JavaFileObject CONTAINS_Y = source("p.P2", """
            package p;
            public class P2 implements java.util.function.Predicate<String> {
                public boolean test(String s) { return s.contains("y"); }
            }
            """);

    @Test
    void twoConditionVariantsWithoutOrderAreAnErrorNamingEachVariant() {
        Compilation compilation = compile(NOOP_FEATURE, STARTS_WITH_X, CONTAINS_Y,
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class))
                        public class A implements F { public String go() { return "A"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(value = "plain", of = F.class, when = @Condition(matches = P2.class))
                        public class B implements F { public String go() { return "B"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(2);
        assertThat(compilation).hadErrorContaining("Variant p.A of feature \"f\" declares no order. The feature has several conditions");
        assertThat(compilation).hadErrorContaining("Variant p.B of feature \"f\" declares no order");
    }

    @Test
    void aConditionVariantWithoutOrderNextToAnOrderedConditionIsAnError() {
        Compilation compilation = compile(NOOP_FEATURE, STARTS_WITH_X, CONTAINS_Y,
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class), order = 1)
                        public class A implements F { public String go() { return "A"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P2.class))
                        public class B implements F { public String go() { return "B"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Variant p.B of feature \"f\" declares no order");
    }

    private static DispatchHarness twoConditionVariantsWithOrder() {
        Compilation compilation = compile(NOOP_FEATURE, STARTS_WITH_X, CONTAINS_Y,
                source("p.A", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P1.class), order = 2)
                        public class A implements F { public String go() { return "A"; } }
                        """),
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = P2.class), order = 1)
                        public class B implements F { public String go() { return "B"; } }
                        """));

        return DispatchHarness.of(compilation);
    }

    @Test
    void aValueMatchingBothConditionsDispatchesTheLowerOrderRegardlessOfSourceOrder() {
        DispatchHarness harness = twoConditionVariantsWithOrder();

        assertThat(harness.dispatch("p.F", "go", "xy")).isEqualTo("B");
    }

    @Test
    void aValueMatchingOnlyTheHigherOrderConditionDispatchesIt() {
        DispatchHarness harness = twoConditionVariantsWithOrder();

        assertThat(harness.dispatch("p.F", "go", "x")).isEqualTo("A");
    }

    @Test
    void twoBooleanConditionVariantsWithoutOrderGetNoSugarHint() {
        Compilation compilation = compile(
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "b", type = FeatureType.BOOLEAN, fallback = FallbackStrategy.NOOP)
                        public interface B { String go(); }
                        """),
                source("p.IsTrue", """
                        package p;
                        public class IsTrue implements java.util.function.Predicate<Boolean> {
                            public boolean test(Boolean b) { return b; }
                        }
                        """),
                source("p.C1", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = B.class, when = @Condition(matches = IsTrue.class))
                        public class C1 implements B { public String go() { return "1"; } }
                        """),
                source("p.C2", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = B.class, when = @Condition(notMatches = IsTrue.class))
                        public class C2 implements B { public String go() { return "2"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(2);
        assertThat(compilation.errors()).noneMatch(error -> error.getMessage(null).contains("@WhenTrue"));
    }

    @Test
    void aWhenTrueVariantAmongConditionsIsToldHowToDeclareItsOrder() {
        Compilation compilation = compile(
                source("p.B", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "b", type = FeatureType.BOOLEAN, fallback = FallbackStrategy.NOOP)
                        public interface B { String go(); }
                        """),
                source("p.IsTrue", """
                        package p;
                        public class IsTrue implements java.util.function.Predicate<Boolean> {
                            public boolean test(Boolean b) { return b; }
                        }
                        """),
                source("p.Conditional", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = B.class, when = @Condition(matches = IsTrue.class), order = 1)
                        public class Conditional implements B { public String go() { return "C"; } }
                        """),
                source("p.On", """
                        package p;
                        import com.flagzen.*;
                        @WhenTrue(of = B.class)
                        public class On implements B { public String go() { return "On"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorContaining("@Variant(booleanValue = true, order = <n>)");
    }
}
