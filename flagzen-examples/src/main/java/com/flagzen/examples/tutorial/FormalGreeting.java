package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(value = "FORMAL", of = Greeting.class)
public class FormalGreeting implements Greeting {
    @Override
    public String greet(String name) {
        return "Good morning, " + name + ".";
    }
}
