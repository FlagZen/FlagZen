package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(value = "CASUAL", of = Greeting.class)
public class CasualGreeting implements Greeting {
    @Override
    public String greet(String name) {
        return "Hey " + name + "!";
    }
}
