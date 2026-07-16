package com.flagzen.acceptance.steps;

import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

/**
 * Step definitions for the flagzen-hooks dispatch-hook domain (walking skeleton, slice-01).
 *
 * <p>Active-RED scaffolds authored in DISTILL: every step runs and fails with an
 * {@code AssertionError} carrying a {@code __SCAFFOLD__} marker that states what DELIVER
 * must implement. This class deliberately references no not-yet-existing production API
 * (no DispatchHook, no hook() builder method) so it compiles against current main.
 *
 * <p>Steps for slices 02-07 are intentionally absent: their scenarios are tagged
 * {@code @pending} and excluded by the {@code not @pending} Cucumber filter until each
 * DELIVER slice removes the tag and implements its steps here.
 */
public class HookDispatchSteps {

    // --- Scenario: Operator sees which variant served a request ---

    @Given("Mei-Lin Chen registered a logging hook via the FlagZen configuration")
    public void meiLinRegisteredALoggingHook() {
        throw new AssertionError("__SCAFFOLD__ slice-01: register a recording hook through the "
                + "production composition root FlagZen.dispatcher(c -> c.provider(p).hook(recordingHook)) "
                + "once the DispatchHook SPI exists");
    }

    @And("her flag provider returns {string} for {string}")
    public void herFlagProviderReturnsFor(String flagValue, String flagKey) {
        throw new AssertionError("__SCAFFOLD__ slice-01: pin " + flagKey + "=" + flagValue
                + " in an InMemoryFlagProvider wired into the SAME hook-configured dispatcher");
    }

    @When("her application dispatches a CheckoutFlow method call")
    public void herApplicationDispatchesACheckoutFlowMethodCall() {
        throw new AssertionError("__SCAFFOLD__ slice-01: resolve CheckoutFlow through the "
                + "hook-configured dispatcher and call a proxy method on the dispatch hot path");
    }

    @Then("her hook receives one dispatch event naming feature {string} and variant {string}")
    public void herHookReceivesOneDispatchEventNaming(String featureKey, String variantValue) {
        throw new AssertionError("__SCAFFOLD__ slice-01: assert the recording hook captured exactly "
                + "one event with featureKey=" + featureKey + " and variantValue=" + variantValue
                + " (verbatim annotation values -- no renaming, no normalization)");
    }

    @And("the dispatched call returns the StreamlinedCheckout behavior unchanged")
    public void theDispatchedCallReturnsStreamlinedCheckoutUnchanged() {
        throw new AssertionError("__SCAFFOLD__ slice-01: assert the proxy call returned the "
                + "StreamlinedCheckout variant behavior -- hooks observe, never influence resolution");
    }

    // --- Scenario: Registration takes minimal code ---

    @Given("Mei-Lin has a working FlagZen application")
    public void meiLinHasAWorkingFlagZenApplication() {
        throw new AssertionError("__SCAFFOLD__ slice-01: build a baseline dispatcher via "
                + "FlagZen.dispatcher(c -> c.provider(p)) with a pinned InMemoryFlagProvider");
    }

    @When("she adds hook registration to her FlagZen configuration")
    public void sheAddsHookRegistrationToHerConfiguration() {
        throw new AssertionError("__SCAFFOLD__ slice-01: add .hook(h) to the existing configuration "
                + "lambda -- the registration delta under measurement");
    }

    @Then("the hook registration change is at most 3 lines")
    public void theHookRegistrationChangeIsAtMostThreeLines() {
        throw new AssertionError("__SCAFFOLD__ slice-01: assert the registration delta is <= 3 lines "
                + "(KPI-1); the one-line form c.provider(p).hook(h) satisfies it");
    }

    @And("no provider-specific instrumentation is added anywhere")
    public void noProviderSpecificInstrumentationIsAdded() {
        throw new AssertionError("__SCAFFOLD__ slice-01: assert registration touches only the FlagZen "
                + "configuration -- zero provider-specific code (KPI-1)");
    }

    // --- Scenario: Dispatch without hooks is unchanged ---

    @Given("a service with no hooks registered")
    public void aServiceWithNoHooksRegistered() {
        throw new AssertionError("__SCAFFOLD__ slice-01: build a dispatcher with zero hooks -- the "
                + "v1.1.x-equivalent baseline configuration");
    }

    @When("it dispatches {string} with provider value {string}")
    public void itDispatchesWithProviderValue(String flagKey, String flagValue) {
        throw new AssertionError("__SCAFFOLD__ slice-01: dispatch " + flagKey + " pinned to "
                + flagValue + " through the hook-free dispatcher");
    }

    @Then("the resolved behavior, fallback semantics, and exceptions are identical to v1.1.x")
    public void theResolvedBehaviorIsIdenticalToV11x() {
        throw new AssertionError("__SCAFFOLD__ slice-01: assert variant selection, fallback semantics, "
                + "and exception behavior match the pre-hook dispatch semantics (R4, KPI-2 behavioral leg)");
    }

    // --- Scenario: Null hook is rejected when the application is configured ---

    @When("she registers a null hook in the FlagZen configuration")
    public void sheRegistersANullHookInTheConfiguration() {
        throw new AssertionError("__SCAFFOLD__ slice-01: attempt c.hook(null) and capture the "
                + "configuration-time failure (D6: registration is null-hostile)");
    }

    @Then("the configuration is rejected before any dispatch occurs")
    public void theConfigurationIsRejectedBeforeAnyDispatch() {
        throw new AssertionError("__SCAFFOLD__ slice-01: assert configuration failed fast at "
                + "registration time -- never deferred to dispatch time (R21)");
    }
}
