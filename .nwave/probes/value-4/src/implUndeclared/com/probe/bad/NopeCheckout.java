package com.probe.bad;

import com.flagzen.Variant;
import com.probe.api.Checkout;

@Variant(value = "NOPE", of = Checkout.class)
public class NopeCheckout implements Checkout {
    public String describe() { return "nope"; }
}
