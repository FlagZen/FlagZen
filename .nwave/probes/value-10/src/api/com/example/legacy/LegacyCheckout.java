package com.example.legacy;

import com.flagzen.Feature;

@Feature("legacy-checkout")
public interface LegacyCheckout {
    enum Variant { CLASSIC, STREAMLINED }

    String checkout();
}
