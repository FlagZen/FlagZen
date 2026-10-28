package com.probe.api;

import com.flagzen.Feature;

@Feature("checkout")
public interface Checkout {
    enum Variant { CLASSIC, STREAMLINED, PREMIUM, LEGACY }
    String describe();
}
