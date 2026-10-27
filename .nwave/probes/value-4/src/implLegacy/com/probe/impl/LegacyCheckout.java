package com.probe.impl;

import com.flagzen.Variant;
import com.probe.api.Checkout;

@Variant(value = "LEGACY", of = Checkout.class)
class LegacyCheckout implements Checkout {
    public String describe() { return "legacy"; }
}
