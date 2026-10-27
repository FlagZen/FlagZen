package com.example.api3;

import com.flagzen.Feature;

/** Module A: the feature. No @Variant exists in this compilation. */
@Feature("xmod-pp-checkout")
public interface PpCheckout {
    enum Variant { CLASSIC }
    String execute();
}
