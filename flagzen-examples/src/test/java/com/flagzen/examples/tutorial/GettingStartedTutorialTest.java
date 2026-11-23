package com.flagzen.examples.tutorial;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.internal.InMemoryFlagProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

/** Mirrors the samples in docs/site/tutorials/getting-started.md. */
class GettingStartedTutorialTest {

    @Test
    void step5_flagValueSelectsVariant() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("greeting", "FORMAL");
        FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        Greeting greeting = dispatcher.resolve(Greeting.class);

        String greeted = greeting.greet("Alice");

        assertThat(greeted).isEqualTo("Good morning, Alice.");
    }

    @Test
    void step6_changingTheFlagChangesTheVariantOfTheSameProxy() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("greeting", "FORMAL");
        FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        Greeting greeting = dispatcher.resolve(Greeting.class);

        String formal = greeting.greet("Alice");
        provider.set("greeting", "CASUAL");
        String casual = greeting.greet("Alice");

        assertThat(formal).isEqualTo("Good morning, Alice.");
        assertThat(casual).isEqualTo("Hey Alice!");
    }

    @ParameterizedTest
    @CsvSource({
            "FORMAL, Alice, 'Good morning, Alice.'",
            "CASUAL, Bob, Hey Bob!",
            "FRIENDS, Charlie, 'What''s up, Charlie? Good to see you!'"
    })
    void step7_thirdVariant(String flagValue, String name, String expected) {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        Greeting greeting = dispatcher.resolve(Greeting.class);
        provider.set("greeting", flagValue);

        assertThat(greeting.greet(name)).isEqualTo(expected);
    }
}
