package com.flagzen.examples;

import com.flagzen.examples.multivalue.Greeting;
import com.flagzen.internal.DefaultFeatureDispatcher;
import com.flagzen.internal.InMemoryFlagProvider;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import static org.assertj.core.api.Assertions.assertThat;

class MultiValueExampleTest {
    @ParameterizedTest
    @CsvSource({
            "FORMAL, Alice, Dear Alice",
            "BUSINESS, Alice, Dear Alice",
            "CASUAL, Bob, Hey Bob!"
    })
    void anyMappedValueResolvesToItsVariant(String flagValue, String name, String expected) {
        var provider = new InMemoryFlagProvider();
        var dispatcher = new DefaultFeatureDispatcher(provider);
        Greeting greeting = dispatcher.resolve(Greeting.class);
        provider.set("greeting-style", flagValue);

        assertThat(greeting.greet(name)).isEqualTo(expected);
    }
}
