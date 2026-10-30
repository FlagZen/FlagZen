package com.flagzen.examples.howto.launchdarkly;

import com.flagzen.Variant;

@Variant(value = "EXPRESS", of = CheckoutFlow.class)
public class ExpressCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "express"; }
}
