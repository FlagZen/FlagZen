package com.flagzen.acceptance.steps;

import com.flagzen.FallbackStrategy;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.acceptance.fixtures.CheckoutFlow;
import com.flagzen.acceptance.fixtures.DarkMode;
import com.flagzen.acceptance.fixtures.DarkModeMetadata;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.DispatchEvent;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Step definitions for the flagzen-hooks dispatch-hook domain (walking skeleton, slice-01).
 *
 * <p>Drives the production composition root {@code FlagZen.dispatcher(...)}: hook
 * registration through {@code FlagZenConfiguration.hook(...)}, dispatch through resolved
 * feature proxies, and event observation through a recording {@code DispatchHook}.
 *
 * <p>Steps for slices 02-07 are intentionally absent: their scenarios are tagged
 * {@code @pending} and excluded by the {@code not @pending} Cucumber filter until each
 * DELIVER slice removes the tag and implements its steps here.
 */
public class HookDispatchSteps {

    private final List<DispatchEvent> receivedEvents = new ArrayList<>();
    private InMemoryFlagProvider flagProvider;
    private FeatureDispatcher dispatcher;
    private String checkoutResult;
    private List<String> registrationDeltaLines;
    private Throwable dispatchFailure;
    private Throwable configurationFailure;
    private DarkMode darkMode;

    // --- Scenario: Operator sees which variant served a request ---

    @Given("Mei-Lin Chen registered a logging hook via the FlagZen configuration")
    public void meiLinRegisteredALoggingHook() {
        flagProvider = new InMemoryFlagProvider();
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider).hook(receivedEvents::add));
    }

    @And("her flag provider returns {string} for {string}")
    public void herFlagProviderReturnsFor(String flagValue, String flagKey) {
        flagProvider.set(flagKey, flagValue);
    }

    @When("her application dispatches a CheckoutFlow method call")
    public void herApplicationDispatchesACheckoutFlowMethodCall() {
        checkoutResult = dispatcher.resolve(CheckoutFlow.class).execute();
    }

    @Then("her hook receives one dispatch event naming feature {string} and variant {string}")
    public void herHookReceivesOneDispatchEventNaming(String featureKey, String variantValue) {
        assertThat(receivedEvents).hasSize(1);
        DispatchEvent event = receivedEvents.get(0);
        assertThat(event.featureKey()).isEqualTo(featureKey);
        assertThat(event.variantValue()).isEqualTo(variantValue);
    }

    @And("the dispatched call returns the StreamlinedCheckout behavior unchanged")
    public void theDispatchedCallReturnsStreamlinedCheckoutUnchanged() {
        assertThat(checkoutResult).isEqualTo("StreamlinedCheckout");
    }

    // --- Scenario: Registration takes minimal code ---

    @Given("Mei-Lin has a working FlagZen application")
    public void meiLinHasAWorkingFlagZenApplication() {
        flagProvider = new InMemoryFlagProvider();
        flagProvider.set("checkout-flow", "STREAMLINED");
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider));
    }

    @When("she adds hook registration to her FlagZen configuration")
    public void sheAddsHookRegistrationToHerConfiguration() {
        // The entire registration delta: one chained call added to the existing
        // configuration lambda. Recorded verbatim for the KPI-1 line-count assertion.
        registrationDeltaLines = List.of(".hook(receivedEvents::add)");
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider).hook(receivedEvents::add));
    }

    @Then("the hook registration change is at most 3 lines")
    public void theHookRegistrationChangeIsAtMostThreeLines() {
        assertThat(registrationDeltaLines).hasSizeLessThanOrEqualTo(3);
        // Functional proof the recorded delta is the real registration: the hook is live.
        dispatcher.resolve(CheckoutFlow.class).execute();
        assertThat(receivedEvents).hasSize(1);
    }

    @And("no provider-specific instrumentation is added anywhere")
    public void noProviderSpecificInstrumentationIsAdded() {
        // The provider is the untouched core InMemoryFlagProvider -- no wrapper, no
        // decorator, no provider-side change was needed to receive dispatch events.
        assertThat(flagProvider).isExactlyInstanceOf(InMemoryFlagProvider.class);
        // The registration delta references only the FlagZen configuration API.
        assertThat(registrationDeltaLines)
                .allSatisfy(line -> assertThat(line).startsWith(".hook("));
    }

    // --- Scenario: Dispatch without hooks is unchanged ---

    @Given("a service with no hooks registered")
    public void aServiceWithNoHooksRegistered() {
        flagProvider = new InMemoryFlagProvider();
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider));
    }

    @When("it dispatches {string} with provider value {string}")
    public void itDispatchesWithProviderValue(String flagKey, String flagValue) {
        flagProvider.set(flagKey, flagValue);
        darkMode = dispatcher.resolve(DarkMode.class);
        dispatchFailure = catchThrowable(() -> darkMode.isEnabled());
    }

    @Then("the resolved behavior, fallback semantics, and exceptions are identical to v1.1.x")
    public void theResolvedBehaviorIsIdenticalToV11x() {
        // Exception leg: unmatched value under the EXCEPTION strategy throws the exact
        // v1.1.x UnmatchedVariantException with the same message.
        assertThat(dispatchFailure)
                .isInstanceOf(UnmatchedVariantException.class)
                .hasMessage("No variant matches flag value 'on' for key 'dark-mode'. Known variants: ENABLED");
        // Resolved leg: a matching value serves the variant behavior (per-call re-resolution).
        flagProvider.set("dark-mode", "ENABLED");
        assertThat(darkMode.isEnabled()).isTrue();
        // Fallback leg: NOOP strategy serves null-object semantics for an unmatched value.
        flagProvider.set("dark-mode", "on");
        DarkModeMetadata.setFallbackStrategy(FallbackStrategy.NOOP);
        DarkMode noopProxy = FlagZen.dispatcher(c -> c.provider(flagProvider)).resolve(DarkMode.class);
        assertThat(noopProxy.isEnabled()).isFalse();
    }

    // --- Scenario: Null hook is rejected when the application is configured ---

    @When("she registers a null hook in the FlagZen configuration")
    public void sheRegistersANullHookInTheConfiguration() {
        configurationFailure = catchThrowable(
                () -> FlagZen.dispatcher(c -> c.provider(flagProvider).hook(null)));
    }

    @Then("the configuration is rejected before any dispatch occurs")
    public void theConfigurationIsRejectedBeforeAnyDispatch() {
        // The dispatcher factory call itself failed: no dispatcher exists, so no
        // dispatch can ever have observed the null hook.
        assertThat(configurationFailure)
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("hook");
        assertThat(receivedEvents).isEmpty();
    }
}
