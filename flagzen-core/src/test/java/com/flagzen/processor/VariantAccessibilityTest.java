package com.flagzen.processor;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;
import java.io.IOException;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit test: a feature's generated metadata names only the variants its own package can
 * reference; every other variant reaches dispatch through the contribution generated in
 * its own package (ADR-031 decision 6). Covers each branch of the accessibility rule.
 */
class VariantAccessibilityTest {

    @Test
    void aPackagePrivateVariantInAnotherPackageIsLeftToItsContribution() throws IOException {
        Compilation compilation = compileWith(variant("com.example.impl", "HiddenCheckout", "class HiddenCheckout"));

        assertThat(compilation).succeeded();
        assertThat(metadata(compilation)).doesNotContain("HiddenCheckout");
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.HiddenCheckout_com_example_api_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("HiddenCheckout::new");
    }

    @Test
    void aPublicVariantInAnotherPackageStaysInTheFeaturesOwnMetadata() throws IOException {
        Compilation compilation = compileWith(variant("com.example.impl", "OpenCheckout", "public class OpenCheckout"));

        assertThat(compilation).succeeded();
        assertThat(metadata(compilation)).contains("com.example.impl.OpenCheckout");
    }

    @Test
    void aPackagePrivateVariantInTheFeaturesOwnPackageStaysInItsMetadata() throws IOException {
        Compilation compilation = compileWith(variant("com.example.api", "LocalCheckout", "class LocalCheckout"));

        assertThat(compilation).succeeded();
        assertThat(metadata(compilation)).contains("com.example.api.LocalCheckout");
    }

    @Test
    void aPublicVariantNestedInAPackagePrivateClassIsLeftToItsContribution() throws IOException {
        Compilation compilation = compileWith(nested("Hidden", "class Hidden"));

        assertThat(compilation).succeeded();
        assertThat(metadata(compilation)).doesNotContain("Inner");
    }

    @Test
    void aPublicVariantNestedInAPublicClassStaysInTheFeaturesOwnMetadata() throws IOException {
        Compilation compilation = compileWith(nested("Open", "public class Open"));

        assertThat(compilation).succeeded();
        assertThat(metadata(compilation)).contains("Open.Inner");
    }

    @Test
    void twoNestedVariantsWithTheSameSimpleNameGetDistinctContributions() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor())
                .compile(feature(), nested("Open", "public class Open"), JavaFileObjects.forSourceString(
                        "com.example.impl.Other", """
                                package com.example.impl;

                                import com.example.api.CheckoutFlow;
                                import com.flagzen.Variant;

                                public class Other {
                                    @Variant(value = "OTHER", of = CheckoutFlow.class)
                                    public static class Inner implements CheckoutFlow {
                                    }
                                }
                                """));

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.Open_Inner_com_example_api_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("Open.Inner::new");
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.Other_Inner_com_example_api_CheckoutFlow_FlagZenContribution")
                .contentsAsUtf8String()
                .contains("Other.Inner::new");
    }

    @Test
    void aNestedDefaultVariantIsAnnouncedUnderItsEnclosingClass() {
        Compilation compilation = javac().withProcessors(new FlagZenProcessor())
                .compile(feature(), JavaFileObjects.forSourceString("com.example.impl.Defaults", """
                        package com.example.impl;

                        import com.example.api.CheckoutFlow;

                        public class Defaults {
                            @com.flagzen.DefaultVariant(of = CheckoutFlow.class)
                            public static class Fallback implements CheckoutFlow {
                            }
                        }
                        """));

        assertThat(compilation).succeeded();
        assertThat(compilation)
                .generatedSourceFile("com.example.impl.Defaults_Fallback_com_example_api_CheckoutFlow_FlagZenDefaultContribution")
                .contentsAsUtf8String()
                .contains("Defaults.Fallback::new");
    }

    private static Compilation compileWith(JavaFileObject variant) {
        return javac().withProcessors(new FlagZenProcessor()).compile(feature(), variant);
    }

    private static String metadata(Compilation compilation) throws IOException {
        return compilation.generatedSourceFile("com.example.api.CheckoutFlow_FlagZenMetadata")
                .orElseThrow()
                .getCharContent(false)
                .toString();
    }

    private static JavaFileObject feature() {
        return JavaFileObjects.forSourceString("com.example.api.CheckoutFlow", """
                package com.example.api;

                import com.flagzen.Feature;

                @Feature("checkout-flow")
                public interface CheckoutFlow {
                }
                """);
    }

    private static JavaFileObject variant(String packageName, String simpleName, String declaration) {
        return JavaFileObjects.forSourceString(packageName + "." + simpleName, """
                package %s;

                import com.example.api.CheckoutFlow;
                import com.flagzen.Variant;

                @Variant(value = "%s", of = CheckoutFlow.class)
                %s implements CheckoutFlow {
                }
                """.formatted(packageName, simpleName.toUpperCase(), declaration));
    }

    private static JavaFileObject nested(String outerName, String outerDeclaration) {
        return JavaFileObjects.forSourceString("com.example.impl." + outerName, """
                package com.example.impl;

                import com.example.api.CheckoutFlow;
                import com.flagzen.Variant;

                %s {
                    @Variant(value = "INNER", of = CheckoutFlow.class)
                    public static class Inner implements CheckoutFlow {
                    }
                }
                """.formatted(outerDeclaration));
    }
}
