package com.flagzen.examples.tutorial;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.internal.InMemoryFlagProvider;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.assertThat;

/** Mirrors the samples in docs/site/tutorials/getting-started.md. */
class GettingStartedTutorialTest {

    @Test
    void step5and6_flagValueSelectsVariant() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("greeting", "FORMAL");

        FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        Greeting greeting = dispatcher.resolve(Greeting.class);

        assertThat(greeting.greet("Alice")).isEqualTo("Good morning, Alice.");

        provider.set("greeting", "CASUAL");
        assertThat(greeting.greet("Alice")).isEqualTo("Hey Alice!");
    }

    @Test
    void step7_thirdVariant() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        Greeting greeting = dispatcher.resolve(Greeting.class);

        provider.set("greeting", "FORMAL");
        assertThat(greeting.greet("Alice")).isEqualTo("Good morning, Alice.");

        provider.set("greeting", "CASUAL");
        assertThat(greeting.greet("Bob")).isEqualTo("Hey Bob!");

        provider.set("greeting", "FRIENDS");
        assertThat(greeting.greet("Charlie")).isEqualTo("What's up, Charlie? Good to see you!");
    }
}
