package com.example.impl3;

import com.example.api3.PpCheckout;
import com.flagzen.Variant;

/** Module B: PACKAGE-PRIVATE variant, different module AND different package from the feature. */
@Variant(of = PpCheckout.class, value = "CLASSIC")
class ClassicPpCheckout implements PpCheckout {
    @Override public String execute() { return "classic-xmod-pp"; }
}
