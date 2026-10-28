package com.example.api;

import com.flagzen.Feature;

@Feature("checkout-flow")
public interface CheckoutFlow {
    enum Variant { CLASSIC, STREAMLINED, PREMIUM }
    String execute();
}
