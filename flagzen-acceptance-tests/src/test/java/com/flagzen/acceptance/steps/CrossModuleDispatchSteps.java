package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout;
import com.flagzen.spi.FlagProvider;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for cross-module variant dispatch: a @Feature compiled in one
 * Gradle module dispatching to a @Variant compiled in a different module.
 */
public class CrossModuleDispatchSteps {

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();
    private FeatureDispatcher dispatcher;
    private String callResult;
    private Exception caughtException;

    @Given("the feature {string} is published by its own module with flag key {string}")
    public void theFeatureIsPublishedByItsOwnModule(String featureName, String flagKey) {
        // fixtures-api is a separate Gradle subproject: it holds the @Feature
        // interface and the FlagZen processor, and contains no @Variant class.
        assertThat(CrossModuleCheckout.class.getName())
                .as("""
                        WHAT: the cross-module feature fixture is not the one this oracle \
                        was written against.
                        WHY: the promise is that a feature compiled in its OWN module \
                        dispatches to a variant from another module; a feature loaded from \
                        the acceptance module itself would prove nothing about module \
                        boundaries.
                        HOW: keep the @Feature interface in \
                        flagzen-acceptance-tests/fixtures-api under \
                        com.flagzen.acceptance.crossmodule.api.""")
                .isEqualTo("com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout");
    }

    @And("the variant {string} for value {string} is compiled in a separate module")
    public void theVariantIsCompiledInASeparateModule(String variantName, String variantValue) {
        String featureSource = codeSourceOf(CrossModuleCheckout.class);
        String variantSource = codeSourceOf(variantClass(variantName));
        assertThat(variantSource)
                .as("""
                        WHAT: the variant %s and the feature CrossModuleCheckout were loaded \
                        from the same compilation output (%s).
                        WHY: this oracle only observes cross-module dispatch if the two are \
                        genuinely separate modules; same-module variants are already covered \
                        by in-module dispatch and would make this scenario pass for the \
                        wrong reason.
                        HOW: keep the variant in \
                        flagzen-acceptance-tests/fixtures-impl-a, a Gradle subproject that \
                        depends on fixtures-api and is never merged into it."""
                        .formatted(variantName, featureSource))
                .isNotEqualTo(featureSource);
    }

    @And("the declared value {string} is implemented by no module")
    public void theDeclaredValueIsImplementedByNoModule(String declaredValue) {
        List<String> declared = Arrays.stream(CrossModuleCheckout.Variant.values())
                .map(Enum::name)
                .toList();
        assertThat(declared)
                .as("""
                        WHAT: %s is not a declared variant value of CrossModuleCheckout \
                        (declared: %s).
                        WHY: the refusal scenario must use a value the feature DECLARES but \
                        no module implements; an undeclared value would test a different \
                        rule.
                        HOW: declare %s in CrossModuleCheckout.Variant and leave it without \
                        any @Variant implementation in any module."""
                        .formatted(declaredValue, declared, declaredValue))
                .contains(declaredValue);
    }

    @And("the cross-module flag provider returns {string} for {string}")
    public void theCrossModuleFlagProviderReturnsFor(String flagValue, String flagKey) {
        flags.put(flagKey, flagValue);
        // Composed through the public consumer surface only: FlagZen.dispatcher plus a
        // FlagProvider written here against the published SPI. A consumer must be able
        // to reach cross-module dispatch from public API alone.
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
    }

    @When("the developer resolves {string} through the cross-module dispatcher")
    public void theDeveloperResolvesThroughTheCrossModuleDispatcher(String featureName) {
        // One stimulus for both scenarios: the Then steps, not this step, discriminate
        // a handled dispatch from a refusal.
        try {
            CrossModuleCheckout proxy = dispatcher.resolve(CrossModuleCheckout.class);
            callResult = proxy.execute();
        } catch (Exception e) {
            // Captured so the Then step reports WHAT/WHY/HOW instead of a bare stack trace.
            caughtException = e;
        }
    }

    @Then("the {string} variant handles the cross-module call")
    public void theVariantHandlesTheCrossModuleCall(String variantName) {
        assertThat(callResult)
                .as("""
                        WHAT: the call on CrossModuleCheckout was not handled by %s; the \
                        dispatch %s.
                        WHY: a @Variant compiled in another module must reach the feature's \
                        merged variant map; if it does not, the feature's own module \
                        generated an empty variant map and the contributing module \
                        announced nothing, so the variant is unreachable for every consumer.
                        HOW: generate one VariantContribution per (variant, feature) pair in \
                        the variant's own package, register it in \
                        META-INF/services/com.flagzen.spi.VariantContribution, and have the \
                        catalog merge those contributions into the variant map handed to \
                        createProxy."""
                        .formatted(variantName, outcomeDescription()))
                .isEqualTo(variantName);
    }

    @Then("the cross-module refusal reports {string} as unmatched for {string}")
    public void theCrossModuleRefusalReportsAsUnmatched(String flagValue, String flagKey) {
        assertThat(caughtException)
                .as("""
                        WHAT: no refusal was raised for the unimplemented declared value \
                        '%s'; the call returned '%s' instead.
                        WHY: cross-module merging must ADD the contributed variants, never \
                        make every value dispatch to something; an unimplemented declared \
                        value must still fail fast under the EXCEPTION fallback.
                        HOW: merge contributions into the variant map only under their own \
                        canonical keys and leave the proxy's unmatched branch intact."""
                        .formatted(flagValue, callResult))
                .isInstanceOf(UnmatchedVariantException.class);
        assertThat(caughtException.getMessage())
                .as("""
                        WHAT: the refusal message does not name the unmatched value '%s' and \
                        its key '%s'.
                        WHY: a refusal that hides which value and key failed cannot be acted \
                        on by the developer who set the flag.
                        HOW: keep the UnmatchedVariantException(flagKey, flagValue, \
                        knownVariants) construction on the unmatched branch."""
                        .formatted(flagValue, flagKey))
                .contains(flagValue)
                .contains(flagKey);
    }

    @And("the cross-module refusal lists {string} among the known variants")
    public void theCrossModuleRefusalListsAmongTheKnownVariants(String contributedValue) {
        assertThat(caughtException.getMessage())
                .as("""
                        WHAT: the refusal message does not list '%s' among the known \
                        variants: %s
                        WHY: this is the discriminator between a merged catalog that \
                        genuinely found no implementation for the requested value, and a \
                        catalog that discovered NOTHING at all. Without it, an empty \
                        variant map would look identical to a correct refusal.
                        HOW: the known-variant set reported by the proxy is the key set of \
                        the merged map, so the cross-module contribution for '%s' must be \
                        present in it."""
                        .formatted(contributedValue, caughtException.getMessage(), contributedValue))
                .contains(contributedValue);
    }

    private String outcomeDescription() {
        if (caughtException != null) {
            return "was refused with " + caughtException.getClass().getSimpleName()
                    + ": " + caughtException.getMessage();
        }
        return "returned '" + callResult + "'";
    }

    private static Class<?> variantClass(String variantName) {
        try {
            return Class.forName("com.flagzen.acceptance.crossmodule.impl." + variantName);
        } catch (ClassNotFoundException e) {
            throw new AssertionError("""
                    WHAT: the cross-module variant class %s is absent from the test runtime \
                    classpath.
                    WHY: without the contributing module on the classpath this oracle cannot \
                    observe cross-module dispatch at all.
                    HOW: keep flagzen-acceptance-tests/fixtures-impl-a on the \
                    testImplementation classpath of flagzen-acceptance-tests."""
                    .formatted(variantName), e);
        }
    }

    private static String codeSourceOf(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation().toString();
    }
}
