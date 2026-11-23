package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.Processor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;
import javax.tools.JavaFileObject;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.io.Writer;
import java.util.Set;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A variant another processor generates in a later round belongs to the feature exactly
 * as a hand-written one does: it counts towards REQUIRED coverage, and an ordered feature
 * bakes it into its proxy instead of treating it as a cross-module contribution.
 */
class LaterRoundVariantTest {

    /**
     * Test-only processor that writes one source file the first time it sees a
     * {@code @Feature}, as code generators such as Lombok-style or protocol tools do.
     */
    private static final class GeneratingProcessor extends AbstractProcessor {

        private final String name;
        private final String source;
        private boolean generated;

        GeneratingProcessor(String name, String source) {
            this.name = name;
            this.source = source;
        }

        @Override
        public Set<String> getSupportedAnnotationTypes() {
            return Set.of("com.flagzen.Feature");
        }

        @Override
        public SourceVersion getSupportedSourceVersion() {
            return SourceVersion.latestSupported();
        }

        @Override
        public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
            if (generated || annotations.isEmpty()) {
                return false;
            }
            generated = true;
            try (Writer writer = processingEnv.getFiler().createSourceFile(name).openWriter()) {
                writer.write(source);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
            return false;
        }
    }

    private static final String GENERATED_VARIANT = """
            package p;
            import com.flagzen.*;
            @Variant(value = "GEN", of = F.class%s)
            public class Gen implements F { public String go() { return "gen"; } }
            """;

    private static Compilation compile(Processor generator, JavaFileObject... sources) {
        return javac().withProcessors(generator, new FlagZenProcessor()).compile(sources);
    }

    @Test
    void aVariantGeneratedInALaterRoundCoversARequiredFeature() {
        Compilation compilation = compile(new GeneratingProcessor("p.Gen", GENERATED_VARIANT.formatted("")),
                JavaFileObjects.forSourceString("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", fallback = FallbackStrategy.REQUIRED)
                        public interface F { String go(); enum Variant { GEN } }
                        """));

        assertThat(compilation).succeededWithoutWarnings();
        assertThat(DispatchHarness.of(compilation).dispatch("p.F", "go", "GEN")).isEqualTo("gen");
    }

    private static DispatchHarness anOrderedFeatureWithAVariantGeneratedInALaterRound() {
        Compilation compilation = compile(new GeneratingProcessor("p.Gen", GENERATED_VARIANT.formatted(", order = 2")),
                JavaFileObjects.forSourceString("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", fallback = FallbackStrategy.NOOP)
                        public interface F { String go(); }
                        """),
                JavaFileObjects.forSourceString("p.StartsWithX", """
                        package p;
                        public class StartsWithX implements java.util.function.Predicate<String> {
                            public boolean test(String s) { return s.startsWith("x"); }
                        }
                        """),
                JavaFileObjects.forSourceString("p.X", """
                        package p;
                        import com.flagzen.*;
                        @Variant(of = F.class, when = @Condition(matches = StartsWithX.class), order = 1)
                        public class X implements F { public String go() { return "x"; } }
                        """));

        assertThat(compilation).succeededWithoutWarnings();
        return DispatchHarness.of(compilation);
    }

    @Test
    void anOrderedFeatureDispatchesAVariantDeclaredInTheFirstRound() {
        DispatchHarness harness = anOrderedFeatureWithAVariantGeneratedInALaterRound();

        assertThat(harness.dispatch("p.F", "go", "x1")).isEqualTo("x");
    }

    @Test
    void anOrderedFeatureBakesAVariantGeneratedInALaterRound() {
        DispatchHarness harness = anOrderedFeatureWithAVariantGeneratedInALaterRound();

        assertThat(harness.dispatch("p.F", "go", "GEN")).isEqualTo("gen");
    }

    @Test
    void aLaterOrderedVariantOfAFeatureWhoseProxyIsAlreadyWrittenIsAClearError() {
        Compilation compilation = compile(new GeneratingProcessor("p.Gen", GENERATED_VARIANT.formatted(", order = 1")),
                JavaFileObjects.forSourceString("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", fallback = FallbackStrategy.NOOP)
                        public interface F { String go(); }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining("Feature \"f\" (F) gained a variant with order or a condition in a later annotation-processing round");
    }

    @Test
    void aFeatureWithoutAnyVariantInItsModuleStillCompilesWithoutWarnings() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.F", """
                        package p;
                        import com.flagzen.*;
                        @Feature(value = "f", fallback = FallbackStrategy.NOOP)
                        public interface F { String go(); }
                        """));

        assertThat(compilation).succeededWithoutWarnings();
        assertThat(DispatchHarness.of(compilation).dispatch("p.F", "go", "anything")).isNull();
    }
}
