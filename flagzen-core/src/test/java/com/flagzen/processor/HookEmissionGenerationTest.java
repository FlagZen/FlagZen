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
 * Verifies the v1.2 hook wiring in generated code: the proxy holds a
 * DispatchHookNotifier and emits a RESOLVED event at the matched-variant exit path;
 * the metadata overrides the 4-argument createProxy and reports metadata version 2.
 *
 * Port-to-port: Java compiler (driving port) -> FlagZenProcessor -> generated source (driven port output).
 */
class HookEmissionGenerationTest {

    @Test
    void generatedProxyEmitsResolvedDispatchEventThroughTheNotifier() throws IOException {
        Compilation compilation = compileCheckoutFlowFeature();

        assertThat(compilation).succeeded();
        String proxySource = generatedSource(compilation, "com.example.CheckoutFlow_FlagZenProxy");

        assertThat(proxySource)
                .contains("DispatchHookNotifier notifier")
                .contains("notifier.dispatched(\"checkout-flow\", DispatchOutcome.RESOLVED, rawValue, rawValue)");
    }

    @Test
    void generatedMetadataOverridesNotifierAwareCreateProxyAndReportsVersionTwo() throws IOException {
        Compilation compilation = compileCheckoutFlowFeature();

        assertThat(compilation).succeeded();
        String metadataSource = generatedSource(compilation, "com.example.CheckoutFlow_FlagZenMetadata");

        assertThat(metadataSource)
                .contains("DispatchHookNotifier notifier")
                .contains("createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP)")
                .contains("public int metadataVersion()")
                .contains("return 2");
    }

    private static Compilation compileCheckoutFlowFeature() {
        JavaFileObject featureInterface = JavaFileObjects.forSourceString(
                "com.example.CheckoutFlow",
                """
                package com.example;

                import com.flagzen.Feature;

                @Feature("checkout-flow")
                public interface CheckoutFlow {
                    void execute();
                }
                """
        );

        JavaFileObject variant = JavaFileObjects.forSourceString(
                "com.example.ClassicCheckout",
                """
                package com.example;

                import com.flagzen.Variant;

                @Variant(value = "CLASSIC", of = CheckoutFlow.class)
                public class ClassicCheckout implements CheckoutFlow {
                    @Override
                    public void execute() {}
                }
                """
        );

        return javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureInterface, variant);
    }

    private static String generatedSource(Compilation compilation, String qualifiedName) throws IOException {
        var sourceFile = compilation.generatedSourceFile(qualifiedName);
        assertThat(sourceFile).isPresent();
        return sourceFile.get().getCharContent(false).toString();
    }
}
