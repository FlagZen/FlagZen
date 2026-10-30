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
 * Verifies the v2.0 hook wiring in generated code: the proxy holds a
 * DispatchHookNotifier and emits a dispatch event at EVERY resolveVariant() exit path
 * with the ADR-026 outcome for that path (RESOLVED, DEFAULT_VARIANT, NOOP_FALLBACK,
 * UNMATCHED_VALUE, FLAG_MISSING), across the map-based string, typed, and ordered
 * proxy shapes; exception paths emit before throwing (event-then-throw). The metadata
 * overrides the 4-argument createProxy and reports metadata version 2.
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
    void generatedMetadataOverridesNotifierAwareCreateProxyAndDeclaresItsContractVersion()
            throws IOException {
        Compilation compilation = compileCheckoutFlowFeature();

        assertThat(compilation).succeeded();
        String metadataSource = generatedSource(compilation, "com.example.CheckoutFlow_FlagZenMetadata");

        assertThat(metadataSource)
                .contains("DispatchHookNotifier notifier")
                .contains("createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP)")
                .contains("public int metadataVersion()")
                .contains("return 3");
    }

    @Test
    void mapBasedStringProxyEmitsAtEveryExitPathAndBeforeEachThrow() throws IOException {
        Compilation compilation = compileCheckoutFlowFeature();

        assertThat(compilation).succeeded();
        String proxySource = generatedSource(compilation, "com.example.CheckoutFlow_FlagZenProxy");

        String defaultVariantEmission =
                "notifier.dispatched(\"checkout-flow\", DispatchOutcome.DEFAULT_VARIANT, null, rawValue)";
        String flagMissingEmission =
                "notifier.dispatched(\"checkout-flow\", DispatchOutcome.FLAG_MISSING, null, null)";
        String unmatchedEmission =
                "notifier.dispatched(\"checkout-flow\", DispatchOutcome.UNMATCHED_VALUE, null, rawValue)";
        assertThat(proxySource)
                .contains(defaultVariantEmission)
                .contains(flagMissingEmission)
                .contains(unmatchedEmission);
        // Event-then-throw: each exception path emits before its throw statement.
        assertThat(proxySource.indexOf(flagMissingEmission))
                .isLessThan(proxySource.indexOf("throw UnmatchedVariantException.noFlagValue"));
        assertThat(proxySource.indexOf(unmatchedEmission))
                .isLessThan(proxySource.indexOf("throw new UnmatchedVariantException"));
    }

    @Test
    void noopFallbackProxyEmitsNoopFallbackBeforeReturningNull() throws IOException {
        JavaFileObject featureInterface = JavaFileObjects.forSourceString(
                "com.example.DarkMode",
                """
                package com.example;

                import com.flagzen.FallbackStrategy;
                import com.flagzen.Feature;

                @Feature(value = "dark-mode", fallback = FallbackStrategy.NOOP)
                public interface DarkMode {
                    void apply();
                }
                """
        );
        JavaFileObject variant = JavaFileObjects.forSourceString(
                "com.example.DarkModeEnabled",
                """
                package com.example;

                import com.flagzen.Variant;

                @Variant(value = "ENABLED", of = DarkMode.class)
                public class DarkModeEnabled implements DarkMode {
                    @Override
                    public void apply() {}
                }
                """
        );

        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureInterface, variant);

        assertThat(compilation).succeeded();
        String proxySource = generatedSource(compilation, "com.example.DarkMode_FlagZenProxy");

        String noopEmission =
                "notifier.dispatched(\"dark-mode\", DispatchOutcome.NOOP_FALLBACK, null, rawValue)";
        assertThat(proxySource).contains(noopEmission);
        // Event-then-return: the NOOP emission precedes the null-object return.
        assertThat(proxySource.indexOf(noopEmission))
                .isLessThan(proxySource.indexOf("return null"));
    }

    @Test
    void typedIntProxyEmitsThroughThePrimitiveOverloadAtEveryExitPath() throws IOException {
        JavaFileObject featureInterface = JavaFileObjects.forSourceString(
                "com.example.RetryPolicy",
                """
                package com.example;

                import com.flagzen.Feature;
                import com.flagzen.FeatureType;

                @Feature(value = "max-retries", type = FeatureType.INT)
                public interface RetryPolicy {
                    int retries();
                }
                """
        );
        JavaFileObject variant = JavaFileObjects.forSourceString(
                "com.example.AggressiveRetry",
                """
                package com.example;

                import com.flagzen.Variant;

                @Variant(intValue = 10, of = RetryPolicy.class)
                public class AggressiveRetry implements RetryPolicy {
                    @Override
                    public int retries() { return 10; }
                }
                """
        );

        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureInterface, variant);

        assertThat(compilation).succeeded();
        String proxySource = generatedSource(compilation, "com.example.RetryPolicy_FlagZenProxy");

        String unmatchedEmission =
                "notifier.dispatched(\"max-retries\", DispatchOutcome.UNMATCHED_VALUE, flagValue.getAsInt())";
        assertThat(proxySource)
                .contains("notifier.dispatched(\"max-retries\", DispatchOutcome.RESOLVED, flagValue.getAsInt())")
                .contains("notifier.dispatched(\"max-retries\", DispatchOutcome.DEFAULT_VARIANT, flagValue.getAsInt())")
                .contains("notifier.dispatched(\"max-retries\", DispatchOutcome.DEFAULT_VARIANT, null, null)")
                .contains("notifier.dispatched(\"max-retries\", DispatchOutcome.FLAG_MISSING, null, null)")
                .contains(unmatchedEmission);
        assertThat(proxySource.indexOf(unmatchedEmission))
                .isLessThan(proxySource.indexOf("throw new UnmatchedVariantException"));
    }

    @Test
    void typedBooleanProxyEmitsThroughThePrimitiveOverloadAtEveryExitPath() throws IOException {
        JavaFileObject featureInterface = JavaFileObjects.forSourceString(
                "com.example.DarkMode",
                """
                package com.example;

                import com.flagzen.Feature;
                import com.flagzen.FeatureType;

                @Feature(value = "dark-mode", type = FeatureType.BOOLEAN)
                public interface DarkMode {
                    String theme();
                }
                """
        );
        JavaFileObject variant = JavaFileObjects.forSourceString(
                "com.example.DarkModeOn",
                """
                package com.example;

                import com.flagzen.WhenTrue;

                @WhenTrue(of = DarkMode.class)
                public class DarkModeOn implements DarkMode {
                    @Override
                    public String theme() { return "dark"; }
                }
                """
        );

        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureInterface, variant);

        assertThat(compilation).succeeded();
        String proxySource = generatedSource(compilation, "com.example.DarkMode_FlagZenProxy");

        String unmatchedEmission =
                "notifier.dispatched(\"dark-mode\", DispatchOutcome.UNMATCHED_VALUE, flagValue.get())";
        assertThat(proxySource)
                .contains("notifier.dispatched(\"dark-mode\", DispatchOutcome.RESOLVED, flagValue.get())")
                .contains("notifier.dispatched(\"dark-mode\", DispatchOutcome.DEFAULT_VARIANT, flagValue.get())")
                .contains("notifier.dispatched(\"dark-mode\", DispatchOutcome.DEFAULT_VARIANT, null, null)")
                .contains("notifier.dispatched(\"dark-mode\", DispatchOutcome.FLAG_MISSING, null, null)")
                .contains(unmatchedEmission);
        assertThat(proxySource.indexOf(unmatchedEmission))
                .isLessThan(proxySource.indexOf("throw new UnmatchedVariantException"));
    }

    @Test
    void orderedDispatchProxyEmitsResolvedInsideEachMatchBranchAndAtTheFallbackTail() throws IOException {
        JavaFileObject featureInterface = JavaFileObjects.forSourceString(
                "com.example.Pricing",
                """
                package com.example;

                import com.flagzen.Feature;

                @Feature("pricing")
                public interface Pricing {
                    String plan();
                }
                """
        );
        JavaFileObject predicate = JavaFileObjects.forSourceString(
                "com.example.IsEnterprise",
                """
                package com.example;

                import java.util.function.Predicate;

                public class IsEnterprise implements Predicate<String> {
                    @Override
                    public boolean test(String value) { return value.startsWith("ent"); }
                }
                """
        );
        JavaFileObject exactVariant = JavaFileObjects.forSourceString(
                "com.example.FreePlan",
                """
                package com.example;

                import com.flagzen.Variant;

                @Variant(value = "free", of = Pricing.class, order = 1)
                public class FreePlan implements Pricing {
                    @Override
                    public String plan() { return "free"; }
                }
                """
        );
        JavaFileObject conditionVariant = JavaFileObjects.forSourceString(
                "com.example.EnterprisePlan",
                """
                package com.example;

                import com.flagzen.Condition;
                import com.flagzen.Variant;

                @Variant(value = "enterprise", of = Pricing.class,
                         when = @Condition(matches = IsEnterprise.class), order = 2)
                public class EnterprisePlan implements Pricing {
                    @Override
                    public String plan() { return "enterprise"; }
                }
                """
        );

        Compilation compilation = javac()
                .withProcessors(new FlagZenProcessor())
                .compile(featureInterface, predicate, exactVariant, conditionVariant);

        assertThat(compilation).succeeded();
        String proxySource = generatedSource(compilation, "com.example.Pricing_FlagZenProxy");

        String unmatchedEmission =
                "notifier.dispatched(\"pricing\", DispatchOutcome.UNMATCHED_VALUE, null, rawValue)";
        // One RESOLVED emission per match branch, each naming its variant's declared
        // value as a compile-time constant -- never the raw value a condition matched.
        assertThat(countOccurrences(proxySource, "DispatchOutcome.RESOLVED")).isEqualTo(2);
        assertThat(proxySource)
                .contains("notifier.dispatched(\"pricing\", DispatchOutcome.RESOLVED, \"free\", rawValue)")
                .contains("notifier.dispatched(\"pricing\", DispatchOutcome.RESOLVED, \"enterprise\", rawValue)")
                .contains("notifier.dispatched(\"pricing\", DispatchOutcome.DEFAULT_VARIANT, null, rawValue)")
                .contains("notifier.dispatched(\"pricing\", DispatchOutcome.FLAG_MISSING, null, null)")
                .contains(unmatchedEmission);
        assertThat(proxySource.indexOf(unmatchedEmission))
                .isLessThan(proxySource.indexOf("throw UnmatchedVariantException.forConditionFeature"));
    }

    private static int countOccurrences(String source, String needle) {
        int count = 0;
        int index = source.indexOf(needle);
        while (index >= 0) {
            count++;
            index = source.indexOf(needle, index + needle.length());
        }
        return count;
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
