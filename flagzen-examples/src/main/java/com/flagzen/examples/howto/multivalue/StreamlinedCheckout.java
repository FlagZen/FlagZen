package com.flagzen.examples.howto.multivalue;

import com.flagzen.Variant;

@Variant(value = "STREAMLINED", of = CheckoutFlow.class)
public class StreamlinedCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "streamlined"; }
}
