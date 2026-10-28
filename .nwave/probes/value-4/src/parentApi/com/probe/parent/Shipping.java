package com.probe.parent;

import com.flagzen.Feature;

@Feature("shipping")
public interface Shipping {
    enum Variant { STANDARD, EXPRESS }
    String ship();
}
