package com.example.pp;

import com.flagzen.Variant;

@Variant(value = "STREAMLINED", of = Checkout.class)
class StreamlinedCheckout implements Checkout {
    @Override
    public String run() {
        return "streamlined";
    }
}
