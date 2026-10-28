package com.example.pp;

import com.flagzen.Variant;

@Variant(value = "CLASSIC", of = Checkout.class)
class ClassicCheckout implements Checkout {
    @Override
    public String run() {
        return "classic";
    }
}
