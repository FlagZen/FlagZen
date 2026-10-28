package com.example.api;

import com.flagzen.Variant;

@Variant(value = "CLASSIC", of = OrderedCheckout.class, order = 1)
public class ClassicOrderedCheckout implements OrderedCheckout {
    @Override
    public String name() {
        return "classic";
    }
}
