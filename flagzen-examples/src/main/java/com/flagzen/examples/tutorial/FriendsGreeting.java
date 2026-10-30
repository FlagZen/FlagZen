package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(value = "FRIENDS", of = Greeting.class)
public class FriendsGreeting implements Greeting {
    @Override
    public String greet(String name) {
        return "What's up, " + name + "? Good to see you!";
    }
}
