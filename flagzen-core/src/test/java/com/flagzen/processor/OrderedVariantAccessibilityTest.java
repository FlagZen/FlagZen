package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * An ordered (condition- or order-based) feature's proxy constructs its variants
 * directly, in the feature's package. A variant that package cannot reference must be a
 * clear processor error on the variant, not a javac error inside generated code.
 */
class OrderedVariantAccessibilityTest {

    private static JavaFileObject source(String name, String body) {
        return JavaFileObjects.forSourceString(name, body);
    }

    private static final JavaFileObject FEATURE = source("api.F", """
            package api;
            import com.flagzen.Feature;
            @Feature("f") public interface F { String go(); }
            """);

    @Test
    void aPackagePrivateVariantInAnotherPackageOfAnOrderedFeatureIsAProcessorError() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(FEATURE,
                source("impl.A", """
                        package impl;
                        import com.flagzen.Variant;
                        import api.F;
                        @Variant(value = "a", of = F.class, order = 1)
                        class A implements F { public String go() { return "a"; } }
                        """));

        assertThat(compilation).failed();
        assertThat(compilation).hadErrorCount(1);
        assertThat(compilation).hadErrorContaining(
                "must be accessible from the feature's package api");
        assertThat(compilation).hadErrorContaining("impl.A");
    }

    @Test
    void aPublicVariantInAnotherPackageOfAnOrderedFeatureStillDispatches() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor()).compile(FEATURE,
                source("impl.A", """
                        package impl;
                        import com.flagzen.Variant;
                        import api.F;
                        @Variant(value = "a", of = F.class, order = 1)
                        public class A implements F { public String go() { return "a"; } }
                        """));

        assertThat(DispatchHarness.of(compilation).dispatch("api.F", "go", "a")).isEqualTo("a");
    }
}
