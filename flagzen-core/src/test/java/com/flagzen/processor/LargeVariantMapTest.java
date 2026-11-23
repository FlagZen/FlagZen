package com.flagzen.processor;

import com.flagzen.spi.FeatureMetadata;
import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * A feature with more than ten variant values -- {@code Map.of}'s largest overload --
 * still generates metadata and contributions that compile and dispatch.
 */
class LargeVariantMapTest {

    private static Compilation elevenValuesOnOneClassAndTwelveOnTheFeature() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(
                JavaFileObjects.forSourceString("p.F", """
                        package p;
                        import com.flagzen.Feature;
                        @Feature("f")
                        public interface F { String go(); }
                        """),
                JavaFileObjects.forSourceString("p.A", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = {"a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k"}, of = F.class)
                        public class A implements F { public String go() { return "A"; } }
                        """),
                JavaFileObjects.forSourceString("p.B", """
                        package p;
                        import com.flagzen.Variant;
                        @Variant(value = "l", of = F.class)
                        public class B implements F { public String go() { return "B"; } }
                        """));

        assertThat(compilation).succeeded();
        return compilation;
    }

    @Test
    void theMetadataHoldsAllTwelveValues() throws Throwable {
        GeneratedFeatures generated = GeneratedFeatures.of(elevenValuesOnOneClassAndTwelveOnTheFeature());

        FeatureMetadata<Object> metadata = generated.metadata("p.F_FlagZenMetadata");

        assertThat(metadata.variantSuppliers()).hasSize(12);
        assertThat(metadata.variantClassNames()).hasSize(12);
    }

    @Test
    void theEleventhValueOfTheClassWithElevenValuesDispatchesToIt() throws Throwable {
        GeneratedFeatures generated = GeneratedFeatures.of(elevenValuesOnOneClassAndTwelveOnTheFeature());

        assertThat(GeneratedFeatures.call(generated.proxy("p.F_FlagZenMetadata", "k"), "go", new Class<?>[0]))
                .isEqualTo("A");
    }

    @Test
    void theTwelfthValueOfTheFeatureDispatchesToItsOwnClass() throws Throwable {
        GeneratedFeatures generated = GeneratedFeatures.of(elevenValuesOnOneClassAndTwelveOnTheFeature());

        assertThat(GeneratedFeatures.call(generated.proxy("p.F_FlagZenMetadata", "l"), "go", new Class<?>[0]))
                .isEqualTo("B");
    }

    @Test
    void theClassWithElevenValuesGeneratesAContribution() {
        Compilation compilation = elevenValuesOnOneClassAndTwelveOnTheFeature();

        assertThat(compilation.generatedSourceFile("p.A_p_F_FlagZenContribution")).isPresent();
    }
}
