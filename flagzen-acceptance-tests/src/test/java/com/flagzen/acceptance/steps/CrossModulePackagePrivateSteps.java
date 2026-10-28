package com.flagzen.acceptance.steps;

import com.flagzen.FlagZen;
import com.flagzen.acceptance.crossmodule.api.ForeignPackageCheckout;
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
 * Step definitions for the cross-module package-private promise: a top-level
 * package-private {@code @Variant} class compiled in a DIFFERENT module and a
 * DIFFERENT package than its {@code @Feature} stays dispatchable through the
 * public {@link FlagZen} API.
 *
 * <p>Composed through the public consumer surface only — {@code FlagZen.dispatcher}
 * plus a step-local {@link FlagProvider}; no {@code com.flagzen.internal} type is
 * touched. The only reflection here is test-side introspection of the fixture's
 * modifiers and package; the dispatch path itself stays reflection-free.
 */
public class CrossModulePackagePrivateSteps {

    private static final String VARIANT_FQN =
            "com.flagzen.acceptance.crossmodule.impl.ClassicForeignPackageCheckout";

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();
    private String callResult;
    private Exception caughtException;

    @Given("the feature {string} is published by a module holding no variant class, with flag key {string}")
    public void theFeatureIsPublishedByAModuleHoldingNoVariantClass(String featureName, String flagKey) {
        assertThat(ForeignPackageCheckout.class.getName())
                .as("""
                        WHAT: the foreign-package feature fixture is not the one this \
                        oracle was written against.
                        WHY: the promise is about a feature published by a module that \
                        cannot see its variant; a feature loaded from the acceptance module \
                        itself, or from the variant's own module, would prove nothing about \
                        module boundaries.
                        HOW: keep the @Feature interface %s in \
                        flagzen-acceptance-tests/fixtures-api under \
                        com.flagzen.acceptance.crossmodule.api."""
                        .formatted(featureName))
                .isEqualTo("com.flagzen.acceptance.crossmodule.api.ForeignPackageCheckout");
        // The flag key is not asserted here: @Feature has CLASS retention, so it is
        // invisible at runtime. A key mismatch is observed instead by the Then step,
        // where the provider's value would never reach the feature.
    }

    @And("the variant {string} for value {string} is package-private in another module and another package")
    public void theVariantIsPackagePrivateInAnotherModuleAndAnotherPackage(String variantName, String variantValue) {
        Class<?> variant = variantClass();
        int modifiers = variant.getModifiers();
        assertThat(Modifier.isPublic(modifiers))
                .as("""
                        WHAT: the variant fixture %s is PUBLIC, so this scenario is no \
                        longer observing a package-private variant (modifiers: %s).
                        WHY: this is one of the oracle's two discriminators. Without it the \
                        scenario would stay green after someone silently widened the \
                        fixture to public, leaving the actual promise — a package-private \
                        variant in a foreign module stays dispatchable — untested.
                        HOW: remove the 'public' modifier from %s and keep it a top-level \
                        class."""
                        .formatted(variantName, Modifier.toString(modifiers), VARIANT_FQN))
                .isFalse();
        assertThat(variant.getEnclosingClass())
                .as("""
                        WHAT: the variant fixture %s is a nested class.
                        WHY: inner and nested variant classes are an explicitly refused \
                        shape; only the TOP-LEVEL package-private case is promised here, \
                        and a nested fixture would observe a different rule.
                        HOW: keep %s as its own top-level class in its own source file."""
                        .formatted(variantName, VARIANT_FQN))
                .isNull();
        assertThat(variant.getPackageName())
                .as("""
                        WHAT: the variant fixture %s lives in the feature's own package \
                        (%s), so this scenario restates the same-package claim instead of \
                        the cross-module one.
                        WHY: this is the oracle's second discriminator. The guarantee under \
                        test is specifically that the variant's package and module differ \
                        from the feature's, which is where a reader would reasonably expect \
                        package-private visibility to break.
                        HOW: keep %s in com.flagzen.acceptance.crossmodule.impl, inside \
                        flagzen-acceptance-tests/fixtures-impl-a."""
                        .formatted(variantName, ForeignPackageCheckout.class.getPackageName(), VARIANT_FQN))
                .isNotEqualTo(ForeignPackageCheckout.class.getPackageName());
        assertThat(codeSourceOf(variant))
                .as("""
                        WHAT: the variant %s and the feature ForeignPackageCheckout were \
                        loaded from the same compilation output (%s).
                        WHY: a same-module variant is already covered elsewhere and would \
                        make this scenario pass for the wrong reason; only a genuinely \
                        separate module exercises the cross-module contribution path.
                        HOW: keep the variant in \
                        flagzen-acceptance-tests/fixtures-impl-a, a Gradle subproject that \
                        depends on fixtures-api and is never merged into it."""
                        .formatted(variantName, codeSourceOf(ForeignPackageCheckout.class)))
                .isNotEqualTo(codeSourceOf(ForeignPackageCheckout.class));
    }

    @And("the foreign-package flag provider returns {string} for {string}")
    public void theForeignPackageFlagProviderReturnsFor(String flagValue, String flagKey) {
        flags.put(flagKey, flagValue);
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        // Reuses the shared holder, which ScenarioHooks already resets per scenario.
        SharedDispatcherHolder.setFlagProvider(provider);
        SharedDispatcherHolder.setDispatcher(FlagZen.dispatcher(config -> config.provider(provider)));
    }

    @When("the developer resolves {string} through the foreign-package dispatcher")
    public void theDeveloperResolvesThroughTheForeignPackageDispatcher(String featureName) {
        // One stimulus; the Then steps alone discriminate the outcome.
        try {
            ForeignPackageCheckout proxy =
                    SharedDispatcherHolder.getDispatcher().resolve(ForeignPackageCheckout.class);
            callResult = proxy.execute();
        } catch (Exception e) {
            caughtException = e;
        }
    }

    @Then("the package-private variant from the other module returns {string}")
    public void thePackagePrivateVariantFromTheOtherModuleReturns(String expectedBehaviour) {
        assertThat(callResult)
                .as("""
                        WHAT: the call on ForeignPackageCheckout did not return the \
                        foreign-module package-private variant's own behaviour '%s'; the \
                        dispatch %s.
                        WHY: a top-level package-private @Variant compiled in a module the \
                        feature cannot see must still reach the feature's merged variant \
                        map. The generated contribution is emitted in the VARIANT's own \
                        package, so a compiled X::new method reference can link to a \
                        non-public class there; if dispatch misses, either the contributing \
                        module announced nothing, or the supplier was emitted in a package \
                        that cannot see the class — and a published guarantee is broken for \
                        every consumer who keeps a variant package-private.
                        HOW: generate one VariantContribution per (variant, feature) pair \
                        in the VARIANT's own package, register it in \
                        META-INF/services/com.flagzen.spi.VariantContribution, and have the \
                        catalog merge those contributions into the variant map handed to \
                        createProxy. Never require a variant class to be public."""
                        .formatted(expectedBehaviour, outcomeDescription()))
                .isEqualTo(expectedBehaviour);
    }

    @And("the foreign-package dispatch raised no access failure")
    public void theForeignPackageDispatchRaisedNoAccessFailure() {
        assertThat(caughtException)
                .as("""
                        WHAT: resolving ForeignPackageCheckout raised %s instead of \
                        dispatching.
                        WHY: this distinguishes the two ways the promise can break. A \
                        refusal means the variant was never discovered; an IllegalAccessError \
                        means the supplier was linked from a package that cannot see the \
                        package-private class. Both are product-visible failures of the \
                        same guarantee, and neither may be reported as a missing-variant \
                        detail alone.
                        HOW: emit the contribution in the variant's own package — which is \
                        always its own jar — so the JVM's package-access check at link time \
                        can never span a package, a jar or a classloader."""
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
                    HOW: keep ClassicForeignPackageCheckout in \
                    flagzen-acceptance-tests/fixtures-impl-a and keep that module on the \
                    testImplementation classpath of flagzen-acceptance-tests."""
                    .formatted(VARIANT_FQN), e);
        }
    }

    private static String codeSourceOf(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation().toString();
    }
}
