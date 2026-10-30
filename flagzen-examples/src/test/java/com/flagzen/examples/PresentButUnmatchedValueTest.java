package com.flagzen.examples;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.examples.hooks.SearchRanking;
import com.flagzen.examples.howto.hooks.Notifier;
import com.flagzen.examples.howto.hooks.Pinger;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Pins the companion to the "provider decides" ruling (2026-10-30): a value the provider serves
 * counts as present even when it matches no variant. FlagZen then uses the {@code @DefaultVariant}
 * when there is one, else the feature's {@code FallbackStrategy}: {@code EXCEPTION} throws
 * {@link UnmatchedVariantException}, {@code NOOP} does nothing.
 */
class PresentButUnmatchedValueTest {

    private final Map<String, String> served = Map.of(
            "howto-hooks-notifier", "PIGEON",
            "howto-hooks-pinger", "PIGEON",
            "search-ranking", "PIGEON");
    private final FlagProvider provider = key -> Optional.ofNullable(served.get(key));
    private final FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));

    @Test
    void unmatchedValueUsesTheDefaultVariantWhenThereIsOne() {
        String result = dispatcher.resolve(Notifier.class).send("hello");

        assertThat(result).isEqualTo(new com.flagzen.examples.howto.hooks.DefaultNotifier().send("hello"));
    }

    @Test
    void unmatchedValueWithExceptionFallbackThrowsUnmatchedVariantException() {
        SearchRanking ranking = dispatcher.resolve(SearchRanking.class);

        assertThatThrownBy(() -> ranking.rank("q")).isInstanceOf(UnmatchedVariantException.class);
    }

    @Test
    void unmatchedValueWithNoopFallbackDoesNothing() {
        assertThat(dispatcher.resolve(Pinger.class).ping()).isNull();
    }
}
