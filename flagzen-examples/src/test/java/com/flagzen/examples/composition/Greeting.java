package com.flagzen.examples.composition;

import com.flagzen.Feature;

/** Test-only feature whose variant asks Spring for a dependency it will not receive. */
@Feature("greeting")
public interface Greeting {
    String greet();
}
