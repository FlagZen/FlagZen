package com.probe.dup2;

import com.flagzen.Variant;
import com.probe.api.Checkout;

@Variant(value = "STREAMLINED", of = Checkout.class)
public class StreamlinedTwo implements Checkout {
    public String describe() { return "two"; }
}
