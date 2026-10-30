package com.flagzen.examples.tutorial;

import com.flagzen.Feature;

@Feature("greeting")
public interface Greeting {
    String greet(String name);
}
