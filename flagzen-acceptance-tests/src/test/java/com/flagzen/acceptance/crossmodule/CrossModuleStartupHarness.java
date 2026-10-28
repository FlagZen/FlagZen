package com.flagzen.acceptance.crossmodule;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout;
import com.flagzen.acceptance.crossmodule.ordered.api.OrderedCrossModuleCheckout;
import com.flagzen.spi.FlagProvider;

import java.util.Optional;

/**
 * Acceptance support: a real application entry point, not a test seam.
 *
 * <p>It starts an application exactly as a consumer does — {@link FlagZen#dispatcher}
 * with a provider written against the published SPI, then {@code resolve} and a call
 * on the returned feature — and prints what the application saw. No
 * {@code com.flagzen.internal} type is named here, so whatever this harness observes,
 * an operator observes too.
 *
 * <p>It runs in a child JVM because the startup refusal under test is GLOBAL to the
 * JVM that builds the feature catalog: a module that must be refused cannot be
 * installed on the shared test runtime without refusing every other scenario. The
 * scenario hands this harness exactly the offending modules it wants judged.
 *
 * <p>Output is a one-line {@code OUTCOME=} tag followed by the full message, because
 * the oracle asserts on the MESSAGE. Before the refusal ships, the application fails
 * here anyway — with an unmatched-variant error that names neither the contributor
 * nor the limitation — so an exit status alone would let the oracle pass for the
 * wrong reason.
 *
 * <p>Usage: {@code CrossModuleStartupHarness <flag-key> <flag-value>}.
 */
public final class CrossModuleStartupHarness {

    /** Printed before a dispatched call's return value. */
    public static final String DISPATCHED = "OUTCOME=DISPATCHED";

    /** Printed before a failed startup or dispatch, ahead of the full message. */
    public static final String FAILED = "OUTCOME=FAILED";

    private CrossModuleStartupHarness() {
    }

    public static void main(String[] args) {
        if (args.length != 2) {
            System.out.println(FAILED);
            System.out.println("harness expects <flag-key> <flag-value>, got " + args.length + " argument(s)");
            System.exit(2);
            return;
        }
        String flagKey = args[0];
        String flagValue = args[1];
        try {
            FlagProvider provider = key -> key.equals(flagKey) ? Optional.of(flagValue) : Optional.empty();
            FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
            // Computed BEFORE anything is printed: printing the tag first would leave a
            // DISPATCHED tag standing in front of a failure that came after it.
            String result = execute(dispatcher, flagKey);
            System.out.println(DISPATCHED);
            System.out.println(result);
        } catch (Throwable failure) {
            System.out.println(FAILED);
            System.out.println(failure.getClass().getName());
            System.out.println(failure.getMessage());
            System.exit(1);
        }
    }

    /**
     * Resolves and calls the feature behind the given flag key through the public
     * dispatcher. A switch rather than reflection: the harness is an application, and
     * an application names the feature interface it consumes.
     */
    private static String execute(FeatureDispatcher dispatcher, String flagKey) {
        return switch (flagKey) {
            case "ordered-cross-module-checkout" ->
                    dispatcher.resolve(OrderedCrossModuleCheckout.class).execute();
            case "cross-module-checkout" ->
                    dispatcher.resolve(CrossModuleCheckout.class).execute();
            default -> throw new IllegalArgumentException(
                    "harness knows no feature for flag key '" + flagKey + "'");
        };
    }
}
