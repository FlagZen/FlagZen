package com.flagzen.processor;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchOutcome;
import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A RESOLVED dispatch event names the variant that matched, never the raw flag value
 * (ADR-026, amended 2026-10-30): the matched variant's declared value in its canonical
 * {@link com.flagzen.spi.VariantKey} form, or -- for a condition-only variant, which
 * declares none -- the variant class's fully qualified name. Consumers such as the
 * statistics collector key counters by it (ADR-028), so it must stay bounded by the
 * declared variants however many distinct values the provider returns.
 *
 * <p>Each test runs the generated proxy with a recording hook and asserts on the events
 * it emitted, not on the text of the generated source.
 */
class ResolvedVariantValueTest {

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
                @Feature(value = "f", type = FeatureType.%s) public interface F { String go(); }
                """.formatted(type));
    }

    private static JavaFileObject variant(String name, String annotation) {
        return source("p." + name, """
                package p;
                import com.flagzen.*;
                %s
                public class %s implements F { public String go() { return "%s"; } }
                """.formatted(annotation, name, name));
    }

    private static JavaFileObject intAtLeast100() {
        return source("p.AtLeast100", """
                package p;
                public class AtLeast100 implements java.util.function.IntPredicate {
                    public boolean test(int v) { return v >= 100; }
                }
                """);
    }

    private static List<DispatchEvent> dispatchEach(Compilation compilation, String... flagValues) {
        List<DispatchEvent> events = new ArrayList<>();
        DispatchHarness.of(compilation).dispatchEach("p.F", "go", events::add, flagValues);
        return events;
    }

    private static String[] range(int fromInclusive, int toExclusive) {
        return IntStream.range(fromInclusive, toExclusive).mapToObj(String::valueOf).toArray(String[]::new);
    }

    @Test
    void anIntConditionMatchedByManyDistinctValuesReportsOnlyTheDeclaredValue() {
        Compilation compilation = compile(feature("INT"), intAtLeast100(),
                variant("Big", "@Variant(intValue = 100, of = F.class, when = @Condition(matches = AtLeast100.class), order = 1)"));

        List<DispatchEvent> events = dispatchEach(compilation, range(100, 1100));

        assertThat(events).hasSize(1000)
                .allMatch(e -> e.outcome() == DispatchOutcome.RESOLVED);
        assertThat(events).extracting(DispatchEvent::variantValue).containsOnly("100");
        assertThat(events).extracting(DispatchEvent::rawFlagValue).doesNotHaveDuplicates()
                .contains("100", "1099");
    }

    @Test
    void aConditionOnlyIntVariantReportsItsFullyQualifiedClassName() {
        Compilation compilation = compile(feature("INT"), intAtLeast100(),
                variant("Big", "@Variant(of = F.class, when = @Condition(matches = AtLeast100.class), order = 1)"));

        List<DispatchEvent> events = dispatchEach(compilation, "100", "250", "99999");

        assertThat(events).extracting(DispatchEvent::variantValue).containsOnly("p.Big");
        assertThat(events).extracting(DispatchEvent::rawFlagValue).containsExactly("100", "250", "99999");
    }

    @Test
    void aNestedConditionOnlyVariantReportsItsCanonicalName() {
        Compilation compilation = compile(feature("INT"), intAtLeast100(),
                source("p.Outer", """
                        package p;
                        import com.flagzen.*;
                        public class Outer {
                            @Variant(of = F.class, when = @Condition(matches = AtLeast100.class), order = 1)
                            public static class Big implements F { public String go() { return "big"; } }
                        }
                        """));

        assertThat(dispatchEach(compilation, "123"))
                .extracting(DispatchEvent::variantValue).containsExactly("p.Outer.Big");
    }

    @Test
    void typedOrderedEmissionPassesAConstantAndThePrimitiveSoTheHookFreePathStringifiesNothing() throws Exception {
        Compilation compilation = compile(feature("INT"), intAtLeast100(),
                variant("Five", "@Variant(intValue = 5, of = F.class, order = 1)"),
                variant("Big", "@Variant(of = F.class, when = @Condition(matches = AtLeast100.class), order = 2)"));

        String proxySource = compilation.generatedSourceFile("p.F_FlagZenProxy").orElseThrow()
                .getCharContent(false).toString();

        assertThat(proxySource)
                .contains("notifier.resolved(\"f\", \"5\", flagValue.getAsInt())")
                .contains("notifier.resolved(\"f\", \"p.Big\", flagValue.getAsInt())");
    }

    @Test
    void anOrderedExactIntBranchReportsTheDeclaredValue() {
        Compilation compilation = compile(feature("INT"), intAtLeast100(),
                variant("Five", "@Variant(intValue = 5, of = F.class, order = 1)"),
                variant("Big", "@Variant(of = F.class, when = @Condition(matches = AtLeast100.class), order = 2)"));

        assertThat(dispatchEach(compilation, "5", "500"))
                .extracting(DispatchEvent::variantValue).containsExactly("5", "p.Big");
    }

    @Test
    void anOrderedLongConditionReportsTheDeclaredValueInCanonicalForm() {
        Compilation compilation = compile(feature("LONG"),
                source("p.Positive", """
                        package p;
                        public class Positive implements java.util.function.LongPredicate {
                            public boolean test(long v) { return v > 0; }
                        }
                        """),
                variant("Zero", "@Variant(longValue = 0L, of = F.class, order = 1)"),
                variant("Up", "@Variant(longValue = 9000000000L, of = F.class, when = @Condition(matches = Positive.class), order = 2)"));

        assertThat(dispatchEach(compilation, "0", "1", "42", "9000000001"))
                .extracting(DispatchEvent::variantValue).containsExactly("0", "9000000000", "9000000000", "9000000000");
    }

    @Test
    void aCloseToMatchReportsTheDeclaredValueNotTheRawDouble() {
        Compilation compilation = compile(feature("DOUBLE"),
                variant("One", "@Variant(doubleValue = @CloseTo(value = 1, delta = 0.5), of = F.class, order = 1)"));

        List<DispatchEvent> events = dispatchEach(compilation, "1", "1.2", "0.75", "1.4999");

        assertThat(events).extracting(DispatchEvent::variantValue).containsOnly("1.0");
        assertThat(events).extracting(DispatchEvent::rawFlagValue).containsExactly("1.0", "1.2", "0.75", "1.4999");
    }

    @Test
    void anOrderedDoubleConditionOnlyVariantReportsItsClassName() {
        Compilation compilation = compile(feature("DOUBLE"),
                source("p.Negative", """
                        package p;
                        public class Negative implements java.util.function.DoublePredicate {
                            public boolean test(double v) { return v < 0; }
                        }
                        """),
                variant("Neg", "@Variant(of = F.class, when = @Condition(matches = Negative.class), order = 1)"));

        assertThat(dispatchEach(compilation, "-1.5", "-3"))
                .extracting(DispatchEvent::variantValue).containsOnly("p.Neg");
    }

    @Test
    void anOrderedBooleanBranchReportsTheDeclaredValueOrTheClassName() {
        Compilation compilation = compile(feature("BOOLEAN"),
                source("p.IsFalse", """
                        package p;
                        public class IsFalse implements java.util.function.Predicate<Boolean> {
                            public boolean test(Boolean v) { return !v; }
                        }
                        """),
                variant("On", "@Variant(booleanValue = true, of = F.class, order = 1)"),
                variant("Off", "@Variant(of = F.class, when = @Condition(matches = IsFalse.class), order = 2)"));

        assertThat(dispatchEach(compilation, "true", "false"))
                .extracting(DispatchEvent::variantValue).containsExactly("true", "p.Off");
    }

    @Test
    void anOrderedStringConditionReportsTheDeclaredValueOrTheClassName() {
        Compilation compilation = compile(feature("STRING"),
                source("p.Ent", """
                        package p;
                        public class Ent implements java.util.function.Predicate<String> {
                            public boolean test(String v) { return v.startsWith("ent"); }
                        }
                        """),
                source("p.Beta", """
                        package p;
                        public class Beta implements java.util.function.Predicate<String> {
                            public boolean test(String v) { return v.startsWith("beta"); }
                        }
                        """),
                variant("Free", "@Variant(value = \"free\", of = F.class, order = 1)"),
                variant("Enterprise", "@Variant(value = \"enterprise\", of = F.class, when = @Condition(matches = Ent.class), order = 2)"),
                variant("Tester", "@Variant(of = F.class, when = @Condition(matches = Beta.class), order = 3)"));

        List<DispatchEvent> events = dispatchEach(compilation, "free", "ent-acme", "ent-globex", "beta-user-17");

        assertThat(events).extracting(DispatchEvent::variantValue)
                .containsExactly("free", "enterprise", "enterprise", "p.Tester");
        assertThat(events).extracting(DispatchEvent::rawFlagValue)
                .containsExactly("free", "ent-acme", "ent-globex", "beta-user-17");
    }

    @Test
    void mapBasedIntDispatchReportsTheCanonicalDeclaredKey() {
        Compilation ints = compile(feature("INT"), variant("Seven", "@Variant(intValue = 7, of = F.class)"));

        assertThat(dispatchEach(ints, "7")).extracting(DispatchEvent::variantValue).containsExactly("7");
    }

    @Test
    void mapBasedLongDispatchReportsTheCanonicalDeclaredKey() {
        Compilation longs = compile(feature("LONG"), variant("Big", "@Variant(longValue = 9000000000L, of = F.class)"));

        assertThat(dispatchEach(longs, "9000000000")).extracting(DispatchEvent::variantValue)
                .containsExactly("9000000000");
    }

    @Test
    void mapBasedDoubleDispatchReportsTheCanonicalDeclaredKey() {
        Compilation doubles = compile(feature("DOUBLE"), variant("One", "@Variant(doubleValue = @CloseTo(1), of = F.class)"));

        // The provider spells the value "1"; the declared key is the canonical "1.0".
        assertThat(dispatchEach(doubles, "1", "1.0")).extracting(DispatchEvent::variantValue)
                .containsExactly("1.0", "1.0");
    }

    @Test
    void mapBasedBooleanDispatchReportsTheCanonicalDeclaredKey() {
        Compilation booleans = compile(feature("BOOLEAN"), variant("On", "@Variant(booleanValue = true, of = F.class)"));

        assertThat(dispatchEach(booleans, "true")).extracting(DispatchEvent::variantValue).containsExactly("true");
    }

    @Test
    void aContributedVariantMatchedThroughTheMergedMapReportsItsCanonicalKey() {
        Compilation api = compile(
                source("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", type = FeatureType.DOUBLE, fallback = FallbackStrategy.NOOP)
                        public interface F { String go(); }
                        """));
        Compilation impl = DispatchHarness.compileAgainst(api,
                source("q.Half", """
                        package q;
                        import com.flagzen.*;
                        import p.F;
                        @Variant(doubleValue = @CloseTo(0.5), of = F.class)
                        public class Half implements F { public String go() { return "half"; } }
                        """));

        List<DispatchEvent> events = new ArrayList<>();
        DispatchHarness.of(api, impl).dispatchEach("p.F", "go", events::add, ".5", "0.50");

        assertThat(events).extracting(DispatchEvent::outcome).containsOnly(DispatchOutcome.RESOLVED);
        assertThat(events).extracting(DispatchEvent::variantValue).containsExactly("0.5", "0.5");
    }
}
