package com.flagzen.spring.fixtures.other;

import com.flagzen.DefaultVariant;
import com.flagzen.Feature;
import com.flagzen.Variant;

/** Test feature; shares its simple name with {@link com.flagzen.spring.fixtures.Greeting}. */
@Feature("other-greeting")
public interface Greeting {

    /**
     * Returns the greeting text.
     *
     * @return the greeting text
     */
    String text();

    /** Variant for flag value HELLO. */
    @Variant(value = "HELLO", of = Greeting.class)
    class Hello implements Greeting {
        @Override
        public String text() {
            return "other hello";
        }
    }

    /** Answers every value no variant claims. */
    @DefaultVariant(of = Greeting.class)
    class Silent implements Greeting {
        @Override
        public String text() {
            return "other silent";
        }
    }
}
