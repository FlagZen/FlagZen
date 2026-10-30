package com.flagzen.examples.howto.togglz;

import com.flagzen.Variant;

@Variant(value = "PREMIUM", of = CheckoutFlow.class)
public class PremiumCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "premium"; }
}
