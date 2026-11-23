package com.flagzen.internal;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.HookFailureHandler;
import org.junit.jupiter.api.Named;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * Unit tests for the hook notifier: delivery order, payload fidelity,
 * the NOOP fast path, snapshot semantics of the hook list, and the
 * ADR-027 failure-isolation contract.
 */
class DispatchHookNotifierTest {

    private static final HookFailureHandler SILENT_HANDLER = (hook, event, failure) -> {
    };

    @Test
    void deliversOneEventToEveryHookInRegistrationOrder() {
        List<String> callOrder = new ArrayList<>();
        DispatchHook first = event -> callOrder.add("first");
        DispatchHook second = event -> callOrder.add("second");
        DispatchHookNotifier notifier = DispatchHookNotifier.of(List.of(first, second));

        notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED");

        assertThat(callOrder).containsExactly("first", "second");
    }

    @Test
    void allHooksReceiveTheSameEventWithVerbatimPayload() {
        List<DispatchEvent> received = new ArrayList<>();
        DispatchHookNotifier notifier = DispatchHookNotifier.of(List.of(received::add, received::add));

        notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED");

        assertThat(received).hasSize(2);
        assertThat(received.get(0)).isSameAs(received.get(1));
        DispatchEvent event = received.get(0);
        assertThat(event.featureKey()).isEqualTo("checkout-flow");
        assertThat(event.outcome()).isEqualTo(DispatchOutcome.RESOLVED);
        assertThat(event.variantValue()).isEqualTo("STREAMLINED");
        assertThat(event.rawFlagValue()).isEqualTo("STREAMLINED");
    }

    @Test
    void aHookThatDispatchesAgainIsNotNotifiedOfItsOwnDispatchAndNeverRecurses() {
        List<String> seen = new ArrayList<>();
        DispatchHookNotifier[] self = new DispatchHookNotifier[1];
        DispatchHook dispatchingHook = event -> {
            seen.add(event.featureKey());
            // what a hook does when it resolves and calls a feature: the proxy notifies again
            self[0].dispatched("inner-flag", DispatchOutcome.RESOLVED, "X", "X");
            self[0].dispatched("inner-int", DispatchOutcome.RESOLVED, 7);
        };
        self[0] = DispatchHookNotifier.of(List.of(dispatchingHook), SILENT_HANDLER);

        Throwable thrown = catchThrowable(() ->
                self[0].dispatched("outer-flag", DispatchOutcome.RESOLVED, "A", "A"));
        self[0].dispatched("next-flag", DispatchOutcome.RESOLVED, "B", "B");

        assertThat(thrown).isNull();
        assertThat(seen).containsExactly("outer-flag", "next-flag");
    }

    @Test
    void aHookOnOneNotifierThatDispatchesThroughAnotherIsSeenByTheOtherNotifiersHooks() {
        List<String> seenByB = new ArrayList<>();
        DispatchHookNotifier notifierB = DispatchHookNotifier.of(
                List.of(event -> seenByB.add(event.featureKey())), SILENT_HANDLER);
        DispatchHookNotifier notifierA = DispatchHookNotifier.of(List.of(
                // a hook on dispatcher A calling a feature resolved from dispatcher B
                event -> notifierB.dispatched("b-flag", DispatchOutcome.RESOLVED, "X", "X")), SILENT_HANDLER);

        notifierA.dispatched("a-flag", DispatchOutcome.RESOLVED, "A", "A");

        assertThat(seenByB).containsExactly("b-flag");
    }

    @Test
    void mutualRecursionAcrossTwoNotifiersStopsAtTheFirstReentry() {
        List<String> seen = new ArrayList<>();
        DispatchHookNotifier[] notifiers = new DispatchHookNotifier[2];
        notifiers[0] = DispatchHookNotifier.of(List.of(event -> {
            seen.add("A:" + event.featureKey());
            notifiers[1].dispatched("b-flag", DispatchOutcome.RESOLVED, "X", "X");
        }), SILENT_HANDLER);
        notifiers[1] = DispatchHookNotifier.of(List.of(event -> {
            seen.add("B:" + event.featureKey());
            notifiers[0].dispatched("a-flag", DispatchOutcome.RESOLVED, "X", "X");
        }), SILENT_HANDLER);

        Throwable thrown = catchThrowable(() ->
                notifiers[0].dispatched("a-flag", DispatchOutcome.RESOLVED, "A", "A"));

        assertThat(thrown).isNull();
        assertThat(seen).containsExactly("A:a-flag", "B:b-flag");
    }

    @Test
    void theReentrancyGuardIsReleasedWhenAHookThrows() {
        List<String> seen = new ArrayList<>();
        DispatchHookNotifier notifier = DispatchHookNotifier.of(List.of(event -> {
            seen.add(event.featureKey());
            throw new IllegalStateException("boom");
        }), SILENT_HANDLER);

        notifier.dispatched("first", DispatchOutcome.RESOLVED, "A", "A");
        notifier.dispatched("second", DispatchOutcome.RESOLVED, "A", "A");

        assertThat(seen).containsExactly("first", "second");
    }

    @Test
    void emptyHookListResolvesToTheSharedNoopSingleton() {
        assertThat(DispatchHookNotifier.of(List.of())).isSameAs(DispatchHookNotifier.NOOP);
    }

    @Test
    void noopNotifierDeliversNothingAndNeverFails() {
        DispatchHookNotifier.NOOP.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED");
        // reaching this point without an exception is the contract
    }

    @Test
    void hookListIsSnapshottedAtConstruction() {
        List<DispatchEvent> received = new ArrayList<>();
        List<DispatchHook> hooks = new ArrayList<>();
        hooks.add(received::add);
        DispatchHookNotifier notifier = DispatchHookNotifier.of(hooks);

        List<DispatchEvent> lateReceived = new ArrayList<>();
        hooks.add(lateReceived::add);
        notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED");

        assertThat(received).hasSize(1);
        assertThat(lateReceived).isEmpty();
    }

    // --- Typed primitive overloads (slice-03: typed proxy shapes) ---

    @Test
    void intOverloadOnResolvedCarriesTheStringifiedValueAsVariantAndRaw() {
        List<DispatchEvent> received = new ArrayList<>();
        DispatchHookNotifier notifier = DispatchHookNotifier.of(List.of(received::add));

        notifier.dispatched("max-retries", DispatchOutcome.RESOLVED, 10);

        assertThat(received).hasSize(1);
        DispatchEvent event = received.get(0);
        assertThat(event.featureKey()).isEqualTo("max-retries");
        assertThat(event.outcome()).isEqualTo(DispatchOutcome.RESOLVED);
        assertThat(event.variantValue()).isEqualTo("10");
        assertThat(event.rawFlagValue()).isEqualTo("10");
    }

    @Test
    void intOverloadOnNonResolvedOutcomeCarriesNullVariantAndTheRawValue() {
        List<DispatchEvent> received = new ArrayList<>();
        DispatchHookNotifier notifier = DispatchHookNotifier.of(List.of(received::add));

        notifier.dispatched("max-retries", DispatchOutcome.UNMATCHED_VALUE, 42);

        assertThat(received).hasSize(1);
        DispatchEvent event = received.get(0);
        assertThat(event.outcome()).isEqualTo(DispatchOutcome.UNMATCHED_VALUE);
        assertThat(event.variantValue()).isNull();
        assertThat(event.rawFlagValue()).isEqualTo("42");
    }

    @Test
    void longOverloadStringifiesItsValue() {
        DispatchEvent event = singleEventFrom(notifier ->
                notifier.dispatched("rate-limit", DispatchOutcome.RESOLVED, 50000L));

        assertThat(event.variantValue()).isEqualTo("50000");
    }

    @Test
    void doubleOverloadStringifiesItsValue() {
        DispatchEvent event = singleEventFrom(notifier ->
                notifier.dispatched("sample-rate", DispatchOutcome.RESOLVED, 0.25));

        assertThat(event.variantValue()).isEqualTo("0.25");
    }

    @Test
    void booleanOverloadStringifiesItsValue() {
        DispatchEvent event = singleEventFrom(notifier ->
                notifier.dispatched("dark-mode", DispatchOutcome.RESOLVED, true));

        assertThat(event.variantValue()).isEqualTo("true");
    }

    @Test
    void resolvedIntOverloadCarriesTheGivenVariantValueAndTheStringifiedRawValue() {
        DispatchEvent event = singleEventFrom(notifier -> notifier.resolved("max-retries", "100", 4711));

        assertResolved(event, "max-retries", "100", "4711");
    }

    @Test
    void resolvedLongOverloadCarriesTheGivenVariantValueAndTheStringifiedRawValue() {
        DispatchEvent event = singleEventFrom(notifier ->
                notifier.resolved("rate-limit", "com.example.Unlimited", 50000L));

        assertResolved(event, "rate-limit", "com.example.Unlimited", "50000");
    }

    @Test
    void resolvedDoubleOverloadCarriesTheGivenVariantValueAndTheStringifiedRawValue() {
        DispatchEvent event = singleEventFrom(notifier -> notifier.resolved("sample-rate", "0.25", 0.2501));

        assertResolved(event, "sample-rate", "0.25", "0.2501");
    }

    @Test
    void resolvedBooleanOverloadCarriesTheGivenVariantValueAndTheStringifiedRawValue() {
        DispatchEvent event = singleEventFrom(notifier ->
                notifier.resolved("dark-mode", "com.example.Off", false));

        assertResolved(event, "dark-mode", "com.example.Off", "false");
    }

    static Stream<Arguments> noopNotifierCalls() {
        return Stream.of(
                noopCall("resolved(int)", notifier -> notifier.resolved("max-retries", "100", 4711)),
                noopCall("resolved(long)", notifier -> notifier.resolved("rate-limit", "1", 1L)),
                noopCall("resolved(double)", notifier -> notifier.resolved("sample-rate", "0.5", 0.5)),
                noopCall("resolved(boolean)", notifier -> notifier.resolved("dark-mode", "false", false)),
                noopCall("dispatched(int)",
                        notifier -> notifier.dispatched("max-retries", DispatchOutcome.RESOLVED, 10)),
                noopCall("dispatched(long)",
                        notifier -> notifier.dispatched("rate-limit", DispatchOutcome.FLAG_MISSING, 1L)),
                noopCall("dispatched(double)",
                        notifier -> notifier.dispatched("sample-rate", DispatchOutcome.NOOP_FALLBACK, 0.5)),
                noopCall("dispatched(boolean)",
                        notifier -> notifier.dispatched("dark-mode", DispatchOutcome.UNMATCHED_VALUE, false)));
    }

    @ParameterizedTest
    @MethodSource("noopNotifierCalls")
    void noopNotifierOverloadsDeliverNothingAndNeverFail(Consumer<DispatchHookNotifier> call) {
        assertThatCode(() -> call.accept(DispatchHookNotifier.NOOP)).doesNotThrowAnyException();
    }

    private static Arguments noopCall(String name, Consumer<DispatchHookNotifier> call) {
        return Arguments.of(Named.of(name, call));
    }

    private static DispatchEvent singleEventFrom(Consumer<DispatchHookNotifier> dispatch) {
        List<DispatchEvent> received = new ArrayList<>();
        dispatch.accept(DispatchHookNotifier.of(List.of(received::add)));
        assertThat(received).hasSize(1);
        return received.get(0);
    }

    private static void assertResolved(DispatchEvent event, String featureKey, String variantValue, String rawFlagValue) {
        assertThat(event.outcome()).isEqualTo(DispatchOutcome.RESOLVED);
        assertThat(event.featureKey()).isEqualTo(featureKey);
        assertThat(event.variantValue()).isEqualTo(variantValue);
        assertThat(event.rawFlagValue()).isEqualTo(rawFlagValue);
    }

    // --- ADR-027 failure isolation ---

    @Test
    void aThrowingHookNeverPropagatesToTheDispatchCaller() {
        DispatchHook throwingHook = event -> {
            throw new NullPointerException("hook bug");
        };
        DispatchHookNotifier notifier = DispatchHookNotifier.of(List.of(throwingHook), SILENT_HANDLER);

        Throwable observedByCaller = catchThrowable(
                () -> notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED"));

        assertThat(observedByCaller).isNull();
    }

    @Test
    void remainingHooksStillReceiveTheEventAfterAFailure() {
        DispatchHook throwingHook = event -> {
            throw new NullPointerException("hook bug");
        };
        List<DispatchEvent> received = new ArrayList<>();
        DispatchHookNotifier notifier =
                DispatchHookNotifier.of(List.of(throwingHook, received::add), SILENT_HANDLER);

        notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED");

        assertThat(received).hasSize(1);
    }

    @Test
    void failuresAreRoutedToTheHandlerWithHookIdentityEventAndThrowable() {
        NullPointerException plantedFailure = new NullPointerException("hook bug");
        DispatchHook throwingHook = event -> {
            throw plantedFailure;
        };
        List<HandlerCall> handlerCalls = new ArrayList<>();
        HookFailureHandler capturingHandler =
                (hook, event, failure) -> handlerCalls.add(new HandlerCall(hook, event, failure));
        DispatchHookNotifier notifier = DispatchHookNotifier.of(List.of(throwingHook), capturingHandler);

        notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED");

        assertThat(handlerCalls).hasSize(1);
        HandlerCall handlerCall = handlerCalls.get(0);
        assertThat(handlerCall.hook()).isSameAs(throwingHook);
        assertThat(handlerCall.event().featureKey()).isEqualTo("checkout-flow");
        assertThat(handlerCall.failure()).isSameAs(plantedFailure);
    }

    @Test
    void virtualMachineErrorFromAHookPropagatesAndAbortsDelivery() {
        OutOfMemoryError jvmFailure = new OutOfMemoryError("simulated");
        DispatchHook fatalHook = event -> {
            throw jvmFailure;
        };
        List<DispatchEvent> received = new ArrayList<>();
        List<Throwable> handled = new ArrayList<>();
        DispatchHookNotifier notifier = DispatchHookNotifier.of(
                List.of(fatalHook, received::add), (hook, event, failure) -> handled.add(failure));

        Throwable observedByCaller = catchThrowable(
                () -> notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED"));

        assertThat(observedByCaller).isSameAs(jvmFailure);
        assertThat(received).isEmpty();
        assertThat(handled).isEmpty();
    }

    @Test
    void nonVirtualMachineErrorIsContainedLikeAnyOtherFailure() {
        NoClassDefFoundError linkageFailure = new NoClassDefFoundError("com/example/MissingMetricsSink");
        DispatchHook misdeployedHook = event -> {
            throw linkageFailure;
        };
        List<Throwable> handled = new ArrayList<>();
        DispatchHookNotifier notifier = DispatchHookNotifier.of(
                List.of(misdeployedHook), (hook, event, failure) -> handled.add(failure));

        Throwable observedByCaller = catchThrowable(
                () -> notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED"));

        assertThat(observedByCaller).isNull();
        assertThat(handled).containsExactly(linkageFailure);
    }

    @Test
    void aThrowingFailureHandlerIsSwallowedAndDeliveryContinues() {
        DispatchHook throwingHook = event -> {
            throw new NullPointerException("hook bug");
        };
        List<DispatchEvent> received = new ArrayList<>();
        HookFailureHandler throwingHandler = (hook, event, failure) -> {
            throw new IllegalStateException("handler bug");
        };
        DispatchHookNotifier notifier =
                DispatchHookNotifier.of(List.of(throwingHook, received::add), throwingHandler);

        Throwable observedByCaller = catchThrowable(
                () -> notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED"));

        assertThat(observedByCaller).isNull();
        assertThat(received).hasSize(1);
    }

    @Test
    void virtualMachineErrorFromTheFailureHandlerPropagatesAndAbortsDelivery() {
        DispatchHook throwingHook = event -> {
            throw new NullPointerException("hook bug");
        };
        List<DispatchEvent> received = new ArrayList<>();
        OutOfMemoryError jvmFailure = new OutOfMemoryError("simulated");
        HookFailureHandler fatalHandler = (hook, event, failure) -> {
            throw jvmFailure;
        };
        DispatchHookNotifier notifier =
                DispatchHookNotifier.of(List.of(throwingHook, received::add), fatalHandler);

        Throwable observedByCaller = catchThrowable(
                () -> notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED"));

        assertThat(observedByCaller).isSameAs(jvmFailure);
        assertThat(received).isEmpty();
    }

    @Test
    void singleArgumentFactoryDefaultsToTheLoggingFailureHandler() {
        // Behavioral pin: without an explicit handler the notifier still contains
        // failures (default handler = LoggingHookFailureHandler, covered separately).
        DispatchHook throwingHook = event -> {
            throw new NullPointerException("hook bug");
        };
        DispatchHookNotifier notifier = DispatchHookNotifier.of(List.of(throwingHook));

        Throwable observedByCaller = catchThrowable(
                () -> notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, "STREAMLINED", "STREAMLINED"));

        assertThat(observedByCaller).isNull();
    }

    /** One failure-handler invocation as captured by a recording handler. */
    private record HandlerCall(DispatchHook hook, DispatchEvent event, Throwable failure) {
    }
}
