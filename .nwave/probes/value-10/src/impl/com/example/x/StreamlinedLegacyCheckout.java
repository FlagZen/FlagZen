package com.example.x;

import com.example.legacy.LegacyCheckout;
import com.flagzen.Variant;

@Variant(value = "STREAMLINED", of = LegacyCheckout.class)
public class StreamlinedLegacyCheckout implements LegacyCheckout {
    @Override
    public String checkout() {
        return "streamlined-from-other-module";
    }
}
