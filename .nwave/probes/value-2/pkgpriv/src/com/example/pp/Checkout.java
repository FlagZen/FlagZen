package com.example.pp;

import com.flagzen.Feature;

@Feature("checkout")
public interface Checkout {
    enum Variant { CLASSIC, STREAMLINED }
    String run();
}
