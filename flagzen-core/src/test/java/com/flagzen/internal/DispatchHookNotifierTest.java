package com.flagzen.internal;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for the hook notifier: delivery order, payload fidelity,
 * the NOOP fast path, and snapshot semantics of the hook list.
 */
class DispatchHookNotifierTest {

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
}
