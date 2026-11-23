package com.flagzen.examples.howto.hooks;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.examples.hooks.SearchRanking;
import com.flagzen.hooks.UsageStatisticsCollector;
import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Backs the outcome table, the error-containment claims and the Spring wiring of
 * docs/site/how-to/hooks.md. The code samples themselves are backed by
 * {@code HooksExampleTest}.
 */
class HooksHowToTest {

    private final Map<String, String> flags = new ConcurrentHashMap<>();
    private final FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
    private final List<DispatchEvent> events = new ArrayList<>();
    private final FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider).hook(events::add));

    @Test
    void resolvedCarriesTheMatchedVariantAndRawValue() {
        flags.put("howto-hooks-notifier", "EMAIL");

        dispatcher.resolve(Notifier.class).send("hi");

        assertThat(events).singleElement().satisfies(e -> {
            assertThat(e.featureKey()).isEqualTo("howto-hooks-notifier");
            assertThat(e.outcome()).isEqualTo(DispatchOutcome.RESOLVED);
            assertThat(e.variantValue()).isEqualTo("EMAIL");
            assertThat(e.rawFlagValue()).isEqualTo("EMAIL");
        });
    }

    @Test
    void defaultVariantOutcomeForMissingAndUnmatchedValues() {
        dispatcher.resolve(Notifier.class).send("missing");
        flags.put("howto-hooks-notifier", "PIGEON");
        dispatcher.resolve(Notifier.class).send("unmatched");

        assertThat(events).extracting(DispatchEvent::outcome)
                .containsExactly(DispatchOutcome.DEFAULT_VARIANT, DispatchOutcome.DEFAULT_VARIANT);
        assertThat(events).extracting(DispatchEvent::variantValue).containsOnlyNulls();
        assertThat(events).extracting(DispatchEvent::rawFlagValue).containsExactly(null, "PIGEON");
    }

    @Test
    void noopFallbackOutcome() {
        dispatcher.resolve(Pinger.class).ping();

        assertThat(events).singleElement()
                .extracting(DispatchEvent::outcome).isEqualTo(DispatchOutcome.NOOP_FALLBACK);
    }

    @Test
    void flagMissingIsObservedBeforeTheException() {
        SearchRanking ranking = dispatcher.resolve(SearchRanking.class);

        assertThatThrownBy(() -> ranking.rank("q")).isInstanceOf(RuntimeException.class);
        assertThat(events).singleElement().satisfies(e -> {
            assertThat(e.outcome()).isEqualTo(DispatchOutcome.FLAG_MISSING);
            assertThat(e.rawFlagValue()).isNull();
        });
    }

    @Test
    void aProviderThatThrowsProducesNoEvent() {
        FlagProvider broken = key -> {
            throw new IllegalStateException("backend down");
        };
        FeatureDispatcher d = FlagZen.dispatcher(c -> c.provider(broken).hook(events::add));

        assertThatThrownBy(() -> d.resolve(Notifier.class).send("x"))
                .isInstanceOf(IllegalStateException.class);
        assertThat(events).isEmpty();
    }

    @Test
    void noEventIsEmittedOnResolve() {
        flags.put("howto-hooks-notifier", "EMAIL");

        dispatcher.resolve(Notifier.class);

        assertThat(events).isEmpty();
    }

    @Test
    void eventIsEmittedOnTheProxyCall() {
        flags.put("howto-hooks-notifier", "EMAIL");
        Notifier notifier = dispatcher.resolve(Notifier.class);

        notifier.send("a");

        assertThat(events).hasSize(1);
    }

    @Test
    void lambdaHookIsInvokedOncePerDispatch() {
        int[] counter = {0};
        FeatureDispatcher d = FlagZen.dispatcher(c -> c.provider(provider).hook(event -> counter[0]++));
        flags.put("howto-hooks-notifier", "EMAIL");

        d.resolve(Notifier.class).send("a");

        assertThat(counter[0]).isEqualTo(1);
    }

    @Test
    void nullHookIsRejected() {
        assertThatThrownBy(() -> FlagZen.dispatcher(c -> c.provider(provider).hook(null)))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void virtualMachineErrorsFromAHookAreNotContained() {
        DispatchHook fatal = event -> {
            throw new OutOfMemoryError("simulated");
        };
        FeatureDispatcher d = FlagZen.dispatcher(c -> c.provider(provider).hook(fatal));
        flags.put("howto-hooks-notifier", "EMAIL");
        Notifier notifier = d.resolve(Notifier.class);

        assertThatThrownBy(() -> notifier.send("a")).isInstanceOf(OutOfMemoryError.class);
    }

    @Test
    void aHandlerThatThrowsIsSwallowed() {
        DispatchHook broken = event -> {
            throw new IllegalStateException("hook");
        };
        FeatureDispatcher d = FlagZen.dispatcher(c -> c.provider(provider).hook(broken)
                .hookFailureHandler((hook, event, failure) -> {
                    throw new IllegalStateException("handler");
                }));
        flags.put("howto-hooks-notifier", "EMAIL");

        assertThat(d.resolve(Notifier.class).send("a")).isEqualTo("email:a");
    }

    @Test
    void usageStatisticsKeepFallbacksOutOfVariantCounts() {
        UsageStatisticsCollector collector = new UsageStatisticsCollector();
        FeatureDispatcher d = FlagZen.dispatcher(c -> c.provider(provider).hook(collector));
        flags.put("howto-hooks-notifier", "EMAIL");
        Notifier notifier = d.resolve(Notifier.class);
        notifier.send("a");
        flags.put("howto-hooks-notifier", "PIGEON");
        notifier.send("b");

        var usage = collector.snapshot().features().get("howto-hooks-notifier");
        assertThat(usage.variantCounts()).containsOnlyKeys("EMAIL");
        assertThat(usage.outcomeCounts())
                .containsEntry(DispatchOutcome.RESOLVED, 1L)
                .containsEntry(DispatchOutcome.DEFAULT_VARIANT, 1L);
    }
}
