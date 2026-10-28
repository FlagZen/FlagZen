package com.flagzen.acceptance.steps;

import com.flagzen.FlagZen;
import com.flagzen.acceptance.crossmodule.api.SamePackageCheckout;
import com.flagzen.spi.FlagProvider;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for the package-private-variant promise: a top-level
 * package-private {@code @Variant} class declared in the feature's OWN package
 * stays dispatchable through the public {@link FlagZen} API.
 *
 * <p>Composed through the public consumer surface only — {@code FlagZen.dispatcher}
 * plus a step-local {@link FlagProvider}. The only reflection here is test-side
 * introspection of the fixture's modifiers; the dispatch path itself stays
 * reflection-free.
 */
public class PackagePrivateVariantSteps {

    private static final String VARIANT_FQN =
            "com.flagzen.acceptance.crossmodule.api.ClassicSamePackageCheckout";

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();
    private String callResult;
    private Exception caughtException;

    @Given("the feature {string} declares flag key {string}")
    public void theFeatureDeclaresFlagKey(String featureName, String flagKey) {
        assertThat(SamePackageCheckout.class.getName())
                .as("""
                        WHAT: the same-package feature fixture is not the one this oracle \
                        was written against.
                        WHY: the promise concerns a variant declared in the FEATURE'S OWN \
                        package; a feature living elsewhere would make the package-private \
                        variant unreachable for a reason that has nothing to do with the \
                        guarantee under test.
                        HOW: keep the @Feature interface %s in \
                        flagzen-acceptance-tests/fixtures-api under \
                        com.flagzen.acceptance.crossmodule.api."""
                        .formatted(featureName))
                .isEqualTo("com.flagzen.acceptance.crossmodule.api.SamePackageCheckout");
    }

    @And("the variant {string} for value {string} is package-private in that feature's own package")
    public void theVariantIsPackagePrivateInTheFeaturesOwnPackage(String variantName, String variantValue) {
        Class<?> variant = variantClass();
        int modifiers = variant.getModifiers();
        assertThat(Modifier.isPublic(modifiers))
                .as("""
                        WHAT: the variant fixture %s is PUBLIC, so this scenario is no \
                        longer observing a package-private variant (modifiers: %s).
                        WHY: this assertion is the oracle's discriminator. Without it the \
                        scenario would report green after someone silently widened the \
                        fixture to public, leaving the actual promise — that a \
                        package-private variant stays dispatchable — untested.
                        HOW: remove the 'public' modifier from %s; keep it a top-level \
                        class in com.flagzen.acceptance.crossmodule.api, the feature's own \
                        package."""
                        .formatted(variantName, Modifier.toString(modifiers), VARIANT_FQN))
                .isFalse();
        assertThat(variant.getEnclosingClass())
                .as("""
                        WHAT: the variant fixture %s is a nested class.
                        WHY: inner and nested variant classes are an explicitly refused \
                        shape; only the TOP-LEVEL package-private case is promised here, and \
                        a nested fixture would observe a different rule.
                        HOW: keep %s as its own top-level class in its own source file."""
                        .formatted(variantName, VARIANT_FQN))
                .isNull();
        assertThat(variant.getPackageName())
                .as("""
                        WHAT: the variant fixture %s is not in the feature's own package.
                        WHY: same-package placement is what makes a compiled %s::new \
                        supplier legal; from another package the class would be invisible \
                        for reasons unrelated to the guarantee.
                        HOW: keep both the feature interface and the variant in \
                        com.flagzen.acceptance.crossmodule.api."""
                        .formatted(variantName, variantName))
                .isEqualTo(SamePackageCheckout.class.getPackageName());
    }

    @And("the same-package flag provider returns {string} for {string}")
    public void theSamePackageFlagProviderReturnsFor(String flagValue, String flagKey) {
        flags.put(flagKey, flagValue);
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        // Reuses the shared holder, which ScenarioHooks already resets per scenario.
        SharedDispatcherHolder.setFlagProvider(provider);
        SharedDispatcherHolder.setDispatcher(FlagZen.dispatcher(config -> config.provider(provider)));
    }

    @When("the developer resolves {string} through the same-package dispatcher")
    public void theDeveloperResolvesThroughTheSamePackageDispatcher(String featureName) {
        // One stimulus; the Then steps alone discriminate the outcome.
        try {
            SamePackageCheckout proxy =
                    SharedDispatcherHolder.getDispatcher().resolve(SamePackageCheckout.class);
            callResult = proxy.execute();
        } catch (Exception e) {
            caughtException = e;
        }
    }

    @Then("the package-private {string} variant handles the call")
    public void thePackagePrivateVariantHandlesTheCall(String variantName) {
        assertThat(callResult)
                .as("""
                        WHAT: the call on SamePackageCheckout was not handled by the \
                        package-private variant %s; the dispatch %s.
                        WHY: a top-level package-private @Variant declared in the feature's \
                        own package must stay reachable. The generated metadata lives in \
                        that same package, so it can hold a compiled %s::new supplier behind \
                        a Supplier<?>; if dispatch misses, the variant was dropped from the \
                        variant map or the supplier was emitted somewhere it cannot see the \
                        class, and a published guarantee is broken.
                        HOW: emit the variant's supplier as a method reference in the \
                        feature's own package and keep it in the variant map handed to \
                        createProxy; never require a variant class to be public."""
                        .formatted(variantName, outcomeDescription(), variantName))
                .isEqualTo(variantName);
    }

    @And("the same-package dispatch raised no refusal")
    public void theSamePackageDispatchRaisedNoRefusal() {
        assertThat(caughtException)
                .as("""
                        WHAT: resolving SamePackageCheckout raised %s instead of dispatching.
                        WHY: this is the falsifier for same-module double-counting. A \
                        same-module variant's value is present BOTH in the feature's own \
                        metadata map and in that variant's own generated contribution, under \
                        the identical contributing class name. A merge that counted those \
                        twice would turn an ordinary same-module variant into a conflict \
                        refusal — this step is where that becomes product-visible.
                        HOW: deduplicate contributions by (feature, variant value) with \
                        class-name equality, so an identical contributing class name merges \
                        to one entry and only a DIFFERENT class name for the same value is \
                        refused."""
                        .formatted(describeException()))
                .isNull();
    }

    private String describeException() {
        return caughtException == null
                ? "nothing"
                : caughtException.getClass().getName() + ": " + caughtException.getMessage();
    }

    private String outcomeDescription() {
        if (caughtException != null) {
            return "was refused with " + describeException();
        }
        return "returned '" + callResult + "'";
    }

    private static Class<?> variantClass() {
        try {
            return Class.forName(VARIANT_FQN);
        } catch (ClassNotFoundException e) {
            throw new AssertionError("""
                    WHAT: the package-private variant fixture %s is absent from the test \
                    runtime classpath.
                    WHY: without it this oracle cannot observe the guarantee at all, and a \
                    missing fixture must never read as a satisfied promise.
                    HOW: keep ClassicSamePackageCheckout in \
                    flagzen-acceptance-tests/fixtures-api and keep fixtures-api on the \
                    testImplementation classpath of flagzen-acceptance-tests."""
                    .formatted(VARIANT_FQN), e);
        }
    }
}
