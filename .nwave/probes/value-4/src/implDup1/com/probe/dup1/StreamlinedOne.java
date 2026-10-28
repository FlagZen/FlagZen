package com.probe.dup1;

import com.flagzen.Variant;
import com.probe.api.Checkout;

@Variant(value = "STREAMLINED", of = Checkout.class)
public class StreamlinedOne implements Checkout {
    public String describe() { return "one"; }
}
