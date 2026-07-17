package com.flagzen.acceptance.steps;

import com.flagzen.FallbackStrategy;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.acceptance.fixtures.CheckoutFlow;
import com.flagzen.acceptance.fixtures.DarkMode;
import com.flagzen.acceptance.fixtures.DarkModeMetadata;
import com.flagzen.acceptance.fixtures.PaymentRetry;
import com.flagzen.acceptance.fixtures.RetryStrategy;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.HookFailureHandler;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Step definitions for the flagzen-hooks dispatch-hook domain (slice-01 walking
 * skeleton, slice-02 hook-failure isolation).
 *
 * <p>Drives the production composition root {@code FlagZen.dispatcher(...)}: hook
 * registration through {@code FlagZenConfiguration.hook(...)}, dispatch through resolved
 * feature proxies, event observation through a recording {@code DispatchHook}, and
 * failure observation through a recording {@link HookFailureHandler}.
 *
 * <p>Slice-03 adds the outcome-taxonomy steps: every {@code DispatchOutcome} kind is
 * observed through a hook while dispatch behavior stays exactly as in v1.1.x. Slice-04
 * usage-statistics steps live in {@link UsageStatisticsSteps}. Steps for slices 05-07
 * are intentionally absent: their scenarios are tagged {@code @pending} and excluded by
 * the {@code not @pending} Cucumber filter until each DELIVER slice removes the tag and
 * implements its steps in its own domain step class.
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
    private DispatchHook throwingHook;
    private final List<DispatchEvent> countingHookEvents = new ArrayList<>();
    private final List<String> hookInvocationOrder = new ArrayList<>();
    private String retryResult;
    private final List<SurfacedHookFailure> surfacedHookFailures = new ArrayList<>();
    private List<List<HookKind>> hookCombinations;
    private List<String> propertyMismatches;
    private int propertyComparisons;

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
        // Shared with the slice-02 isolation scenarios: capture instead of propagate,
        // so "the caller observes no exception from the hook" is a direct assertion.
        dispatchFailure = catchThrowable(
                () -> checkoutResult = dispatcher.resolve(CheckoutFlow.class).execute());
    }

    @Then("her hook receives one dispatch event naming feature {string} and variant {string}")
    public void herHookReceivesOneDispatchEventNaming(String featureKey, String variantValue) {
        DispatchEvent event = theOnlyReceivedEvent();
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

    // --- Scenario: Every registered hook receives every dispatch event (slice-03) ---

    @Given("Marco registered a counting hook and a logging hook")
    public void marcoRegisteredACountingHookAndALoggingHook() {
        flagProvider = new InMemoryFlagProvider();
        flagProvider.set("payment-retry", "STANDARD");
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider)
                .hook(event -> {
                    countingHookEvents.add(event);
                    hookInvocationOrder.add("counting hook");
                })
                .hook(event -> {
                    receivedEvents.add(event);
                    hookInvocationOrder.add("logging hook");
                }));
    }

    @When("the application dispatches PaymentRetry once")
    public void theApplicationDispatchesPaymentRetryOnce() {
        dispatcher.resolve(PaymentRetry.class).execute();
    }

    @Then("both hooks receive the same dispatch event")
    public void bothHooksReceiveTheSameDispatchEvent() {
        assertThat(countingHookEvents).hasSize(1);
        assertThat(receivedEvents).hasSize(1);
        assertThat(countingHookEvents.get(0)).isSameAs(receivedEvents.get(0));
    }

    @And("the hooks are invoked in registration order")
    public void theHooksAreInvokedInRegistrationOrder() {
        assertThat(hookInvocationOrder).containsExactly("counting hook", "logging hook");
    }

    // --- Scenario: Default-variant fallback is visible to the operator (slice-03) ---

    @Then("her hook receives one dispatch event with a default-variant outcome carrying the value {string}")
    public void herHookReceivesOneDefaultVariantEventCarrying(String offendingValue) {
        DispatchEvent event = theOnlyReceivedEvent();
        assertThat(event.outcome()).isEqualTo(DispatchOutcome.DEFAULT_VARIANT);
        assertThat(event.rawFlagValue()).isEqualTo(offendingValue);
        assertThat(event.variantValue()).isNull();
    }

    @And("the default variant handles the call exactly as in v1.1.x")
    public void theDefaultVariantHandlesTheCallExactlyAsInV11x() {
        assertThat(dispatchFailure).isNull();
        assertThat(checkoutResult).isEqualTo("DefaultCheckout");
    }

    // --- Scenario: No-op fallback is visible to the operator (slice-03) ---

    @When("her application dispatches a DarkMode method call")
    public void herApplicationDispatchesADarkModeMethodCall() {
        dispatchFailure = catchThrowable(() -> dispatcher.resolve(DarkMode.class).apply());
    }

    @Then("her hook receives one dispatch event with a noop-fallback outcome")
    public void herHookReceivesOneNoopFallbackEvent() {
        DispatchEvent event = theOnlyReceivedEvent();
        assertThat(event.outcome()).isEqualTo(DispatchOutcome.NOOP_FALLBACK);
        assertThat(event.featureKey()).isEqualTo("dark-mode");
        assertThat(event.variantValue()).isNull();
    }

    @And("the method call does nothing, exactly as in v1.1.x")
    public void theMethodCallDoesNothingExactlyAsInV11x() {
        assertThat(dispatchFailure).isNull();
    }

    // --- Scenario: Unmatched flag value is visible to the operator (slice-03) ---

    @Then("her hook receives one dispatch event with an unmatched-value outcome carrying the value {string}")
    public void herHookReceivesOneUnmatchedValueEventCarrying(String offendingValue) {
        DispatchEvent event = theOnlyReceivedEvent();
        assertThat(event.outcome()).isEqualTo(DispatchOutcome.UNMATCHED_VALUE);
        assertThat(event.rawFlagValue()).isEqualTo(offendingValue);
        assertThat(event.variantValue()).isNull();
    }

    @And("the caller still receives the unmatched variant error exactly as in v1.1.x")
    public void theCallerStillReceivesTheUnmatchedVariantErrorExactlyAsInV11x() {
        assertThat(dispatchFailure)
                .isInstanceOf(UnmatchedVariantException.class)
                .hasMessageContaining("No variant matches flag value")
                .hasMessageContaining("Known variants:");
    }

    // --- Scenario: Missing flag value is visible to the operator (slice-03) ---

    @And("her flag provider has no value for {string}")
    public void herFlagProviderHasNoValueFor(String flagKey) {
        assertThat(flagProvider.getString(flagKey)).isEmpty();
    }

    @Then("her hook receives one dispatch event with a flag-missing outcome")
    public void herHookReceivesOneFlagMissingEvent() {
        DispatchEvent event = theOnlyReceivedEvent();
        assertThat(event.outcome()).isEqualTo(DispatchOutcome.FLAG_MISSING);
        assertThat(event.rawFlagValue()).isNull();
        assertThat(event.variantValue()).isNull();
    }

    @And("the caller still receives the missing-flag error exactly as in v1.1.x")
    public void theCallerStillReceivesTheMissingFlagErrorExactlyAsInV11x() {
        assertThat(dispatchFailure)
                .isInstanceOf(UnmatchedVariantException.class)
                .hasMessageContaining("No flag value was found for key");
    }

    // --- Scenario: Integer-typed dispatch is visible to the operator (slice-03) ---

    @Given("Marco registered a counting hook via the FlagZen configuration")
    public void marcoRegisteredACountingHookViaTheFlagZenConfiguration() {
        flagProvider = new InMemoryFlagProvider();
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider).hook(countingHookEvents::add));
    }

    @And("his flag provider returns integer {int} for {string}")
    public void hisFlagProviderReturnsIntegerFor(int flagValue, String flagKey) {
        flagProvider.set(flagKey, String.valueOf(flagValue));
    }

    @When("his application dispatches a RetryStrategy method call")
    public void hisApplicationDispatchesARetryStrategyMethodCall() {
        dispatchFailure = catchThrowable(
                () -> retryResult = dispatcher.resolve(RetryStrategy.class).execute());
    }

    @Then("his hook receives one dispatch event naming feature {string} and variant {string}")
    public void hisHookReceivesOneDispatchEventNaming(String featureKey, String variantValue) {
        assertThat(countingHookEvents).hasSize(1);
        DispatchEvent event = countingHookEvents.get(0);
        assertThat(event.featureKey()).isEqualTo(featureKey);
        assertThat(event.variantValue()).isEqualTo(variantValue);
    }

    @And("the AggressiveRetry variant handles the call exactly as in v1.1.x")
    public void theAggressiveRetryVariantHandlesTheCallExactlyAsInV11x() {
        assertThat(dispatchFailure).isNull();
        assertThat(retryResult).isEqualTo("AggressiveRetry");
    }

    // --- Scenario: A throwing hook never breaks dispatch (slice-02) ---

    @Given("Mei-Lin registered a hook that throws NullPointerException on every event")
    public void meiLinRegisteredAHookThatThrowsNullPointerExceptionOnEveryEvent() {
        flagProvider = new InMemoryFlagProvider();
        throwingHook = event -> {
            throw new NullPointerException("MetricsHook bug: event sink is null");
        };
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider).hook(throwingHook));
    }

    @Then("the call returns the StreamlinedCheckout behavior")
    public void theCallReturnsTheStreamlinedCheckoutBehavior() {
        assertThat(checkoutResult).isEqualTo("StreamlinedCheckout");
    }

    @And("the caller observes no exception from the hook")
    public void theCallerObservesNoExceptionFromTheHook() {
        assertThat(dispatchFailure).isNull();
    }

    // --- Scenario: One broken hook does not silence the others (slice-02) ---

    @Given("a throwing hook and a healthy counting hook are both registered")
    public void aThrowingHookAndAHealthyCountingHookAreBothRegistered() {
        flagProvider = new InMemoryFlagProvider();
        flagProvider.set("checkout-flow", "STREAMLINED");
        throwingHook = event -> {
            throw new NullPointerException("MetricsHook bug: event sink is null");
        };
        // The broken hook is registered FIRST: the healthy hook only receives events
        // if containment is per-hook, not per-dispatch.
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider)
                .hook(throwingHook)
                .hook(countingHookEvents::add)
                .hookFailureHandler(this::recordSurfacedFailure));
    }

    @When("the application dispatches CheckoutFlow {int} times")
    public void theApplicationDispatchesCheckoutFlowTimes(int times) {
        CheckoutFlow checkoutFlow = dispatcher.resolve(CheckoutFlow.class);
        for (int i = 0; i < times; i++) {
            checkoutFlow.execute();
        }
    }

    @Then("the counting hook has received all {int} events")
    public void theCountingHookHasReceivedAllEvents(int expectedEventCount) {
        assertThat(countingHookEvents).hasSize(expectedEventCount);
    }

    // --- Scenario: Hook failures are visible to the operator (slice-02) ---

    @Given("Mei-Lin registered a hook that throws on every event")
    public void meiLinRegisteredAHookThatThrowsOnEveryEvent() {
        flagProvider = new InMemoryFlagProvider();
        flagProvider.set("checkout-flow", "STREAMLINED");
        throwingHook = event -> {
            throw new IllegalStateException("MetricsHook lost its metrics backend");
        };
        dispatcher = FlagZen.dispatcher(c -> c.provider(flagProvider)
                .hook(throwingHook)
                .hookFailureHandler(this::recordSurfacedFailure));
    }

    @Then("the failure is surfaced with the hook's identity and the thrown exception")
    public void theFailureIsSurfacedWithTheHooksIdentityAndTheThrownException() {
        assertThat(surfacedHookFailures).hasSize(1);
        SurfacedHookFailure surfaced = surfacedHookFailures.get(0);
        assertThat(surfaced.hook()).isSameAs(throwingHook);
        assertThat(surfaced.failure())
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("MetricsHook lost its metrics backend");
        assertThat(surfaced.event().featureKey()).isEqualTo("checkout-flow");
    }

    @And("it is surfaced outside the dispatch call path")
    public void itIsSurfacedOutsideTheDispatchCallPath() {
        // The dispatch call itself completed normally with the correct behavior: the
        // failure traveled the failure-handler channel, never the caller's call path.
        assertThat(dispatchFailure).isNull();
        assertThat(checkoutResult).isEqualTo("StreamlinedCheckout");
    }

    // --- Scenario: Dispatch correctness is independent of hook behavior (slice-02, @property) ---

    @Given("any combination of registered hooks including throwing, slow, and healthy hooks")
    public void anyCombinationOfRegisteredHooksIncludingThrowingSlowAndHealthyHooks() {
        hookCombinations = allHookCombinationsOfUpToThreeHooks();
    }

    @When("every feature is dispatched under each hook combination")
    public void everyFeatureIsDispatchedUnderEachHookCombination() {
        propertyMismatches = new ArrayList<>();
        propertyComparisons = 0;
        for (PropertyDispatchCase dispatchCase : propertyDispatchCases()) {
            DispatchOutcomeObservation hookFree = dispatchCase.dispatchWith(List.of());
            for (List<HookKind> combination : hookCombinations) {
                DispatchOutcomeObservation hooked = dispatchCase.dispatchWith(combination);
                propertyComparisons++;
                if (!hookFree.equals(hooked)) {
                    propertyMismatches.add(dispatchCase.description() + " under " + combination
                            + ": hook-free=" + hookFree + " hooked=" + hooked);
                }
            }
        }
    }

    @Then("every dispatch resolves to exactly the variant it would resolve to with no hooks registered")
    public void everyDispatchResolvesToExactlyTheHookFreeVariant() {
        // Guard against a silently empty sweep: 39 combinations x 9 dispatch cases.
        assertThat(propertyComparisons).isEqualTo(351);
        assertThat(propertyMismatches).isEmpty();
    }

    private void recordSurfacedFailure(DispatchHook hook, DispatchEvent event, Throwable failure) {
        surfacedHookFailures.add(new SurfacedHookFailure(hook, event, failure));
    }

    /** Asserts exactly one event reached the recording logging hook and returns it. */
    private DispatchEvent theOnlyReceivedEvent() {
        assertThat(receivedEvents).hasSize(1);
        return receivedEvents.get(0);
    }

    /**
     * Every ordered hook-kind combination of length 1 to 3:
     * 3 singles + 9 pairs + 27 triples = 39 combinations.
     */
    private static List<List<HookKind>> allHookCombinationsOfUpToThreeHooks() {
        List<List<HookKind>> combinations = new ArrayList<>();
        for (HookKind first : HookKind.values()) {
            combinations.add(List.of(first));
            for (HookKind second : HookKind.values()) {
                combinations.add(List.of(first, second));
                for (HookKind third : HookKind.values()) {
                    combinations.add(List.of(first, second, third));
                }
            }
        }
        return combinations;
    }

    /**
     * The dispatch-case universe for the isolation property: the hook-emitting feature
     * (CheckoutFlow, v2 metadata) across every variant plus unmatched and missing flag
     * values, and DarkMode as a second feature shape (upgraded to v2 metadata in
     * slice-03 for the NOOP-fallback outcome scenario; binary compatibility of v1
     * metadata remains covered by FeatureMetadataDefaultsTest in flagzen-core).
     */
    private static List<PropertyDispatchCase> propertyDispatchCases() {
        Function<FeatureDispatcher, Object> checkout = d -> d.resolve(CheckoutFlow.class).execute();
        Function<FeatureDispatcher, Object> darkMode = d -> d.resolve(DarkMode.class).isEnabled();
        List<PropertyDispatchCase> cases = new ArrayList<>();
        for (String flagValue : Arrays.asList("STREAMLINED", "CLASSIC", "PREMIUM", "EXPRESS", "TURBO", null)) {
            cases.add(new PropertyDispatchCase("CheckoutFlow[" + flagValue + "]", "checkout-flow", flagValue, checkout));
        }
        for (String flagValue : Arrays.asList("ENABLED", "on", null)) {
            cases.add(new PropertyDispatchCase("DarkMode[" + flagValue + "]", "dark-mode", flagValue, darkMode));
        }
        return cases;
    }

    /** A hook failure as delivered to a custom {@link HookFailureHandler}. */
    private record SurfacedHookFailure(DispatchHook hook, DispatchEvent event, Throwable failure) {
    }

    /** The hook-behavior alphabet the property scenario permutes. */
    private enum HookKind {
        THROWING, SLOW, HEALTHY;

        DispatchHook freshHook() {
            return switch (this) {
                case THROWING -> event -> {
                    throw new NullPointerException("property-sweep throwing hook");
                };
                case SLOW -> event -> {
                    try {
                        Thread.sleep(1);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                };
                case HEALTHY -> event -> {
                };
            };
        }
    }

    /** One feature/flag-value dispatch whose outcome is compared hooked vs hook-free. */
    private record PropertyDispatchCase(String description, String flagKey, String flagValue,
                                        Function<FeatureDispatcher, Object> dispatch) {

        DispatchOutcomeObservation dispatchWith(List<HookKind> combination) {
            InMemoryFlagProvider provider = new InMemoryFlagProvider();
            if (flagValue != null) {
                provider.set(flagKey, flagValue);
            }
            FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> {
                c.provider(provider);
                combination.forEach(kind -> c.hook(kind.freshHook()));
                // Silent handler: the sweep plants hundreds of failures by design.
                c.hookFailureHandler((hook, event, failure) -> {
                });
            });
            try {
                return DispatchOutcomeObservation.returned(dispatch.apply(dispatcher));
            } catch (RuntimeException failure) {
                return DispatchOutcomeObservation.threw(failure);
            }
        }
    }

    /** Value-comparable observation of one dispatch: the result or the exception. */
    private record DispatchOutcomeObservation(Object returnedValue, String exceptionType, String exceptionMessage) {

        static DispatchOutcomeObservation returned(Object value) {
            return new DispatchOutcomeObservation(value, null, null);
        }

        static DispatchOutcomeObservation threw(RuntimeException failure) {
            return new DispatchOutcomeObservation(null, failure.getClass().getName(), failure.getMessage());
        }
    }
}
