package com.flagzen.examples.composition;

import com.flagzen.DefaultVariant;
import com.flagzen.Variant;

@DefaultVariant(of = Checkout.class)
@Variant(value = "CLASSIC", of = Checkout.class)
public class ClassicCheckout implements Checkout {
    @Override
    public String pay(int cents) {
        return "classic: invoice for " + cents;
    }
}
