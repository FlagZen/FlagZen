package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A {@code @WhenTrue} or {@code @WhenFalse} without {@code of} targets the one
 * {@code @Feature} its class implements. The feature pass and the contribution pass infer
 * that target through one routine, so a record and a class infer alike, and a class whose
 * target cannot be inferred is told to name it instead of being ignored.
 */
class SugarTargetInferenceTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static Compilation compile(JavaFileObject... sources) {
        return javac().withProcessors(new FlagZenProcessor()).compile(sources);
    }

    private static JavaFileObject requiredBooleanFeature(String name, String key) {
        return source("p." + name, """
                package p;
                import com.flagzen.*;
                @Feature(value = "%s", type = FeatureType.BOOLEAN, fallback = FallbackStrategy.REQUIRED)
                public interface %s { String go(); }
                """.formatted(key, name));
    }

    private static DispatchHarness ofLessSugarOnRecordsCoveringARequiredFeature() {
        Compilation compilation = compile(requiredBooleanFeature("B", "b"),
                source("p.On", """
                        package p;
                        import com.flagzen.*;
                        @WhenTrue public record On() implements B { public String go() { return "on"; } }
                        """),
                source("p.Off", """
                        package p;
                        import com.flagzen.*;
                        @WhenFalse public record Off() implements B { public String go() { return "off"; } }
                        """));

        return DispatchHarness.of(compilation);
    }

    @Test
    void ofLessSugarOnARecordDispatchesTrueToTheWhenTrueVariant() {
        DispatchHarness harness = ofLessSugarOnRecordsCoveringARequiredFeature();

        assertThat(harness.dispatch("p.B", "go", "true")).isEqualTo("on");
    }

    @Test
    void ofLessSugarOnARecordDispatchesFalseToTheWhenFalseVariant() {
        DispatchHarness harness = ofLessSugarOnRecordsCoveringARequiredFeature();

        assertThat(harness.dispatch("p.B", "go", "false")).isEqualTo("off");
    }

    @Test
    void ofLessSugarOnARecordContributesFromAnotherModule() {
        Compilation api = compile(source("p.B", """
                package p;
                import com.flagzen.*;
                @Feature(value = "b", type = FeatureType.BOOLEAN, fallback = FallbackStrategy.NOOP)
                public interface B { String go(); }
                """));
        Compilation impl = DispatchHarness.compileAgainst(api, source("q.On", """
                package q;
                import com.flagzen.*;
                @WhenTrue public record On() implements p.B { public String go() { return "on"; } }
                """));

        assertThat(DispatchHarness.of(api, impl).dispatch("p.B", "go", "true")).isEqualTo("on");
    }

    @Test
    void ofLessSugarOnAClassImplementingTwoFeaturesIsAnErrorAskingForOf() {
        Compilation compilation = compile(requiredBooleanFeature("B", "b"), requiredBooleanFeature("C", "c"),
                source("p.Both", """
                        package p;
                        import com.flagzen.*;
                        @WhenTrue public class Both implements B, C { public String go() { return "both"; } }
                        """),
                source("p.DB", """
                        package p;
                        import com.flagzen.*;
                        @DefaultVariant(of = B.class) public class DB implements B { public String go() { return "d"; } }
                        """),
                source("p.DC", """
                        package p;
                        import com.flagzen.*;
                        @DefaultVariant(of = C.class) public class DC implements C { public String go() { return "d"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("@WhenTrue on Both must name its feature");
    }
}
