package com.example.legacy;

import com.flagzen.Variant;

@Variant(value = "CLASSIC", of = LegacyCheckout.class)
public class ClassicLegacyCheckout implements LegacyCheckout {
    @Override
    public String checkout() {
        return "classic";
    }
}
