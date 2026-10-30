package com.flagzen.examples.composition;

import com.flagzen.DefaultVariant;
import com.flagzen.Variant;

@DefaultVariant(of = PaymentGateway.class)
@Variant(value = "CARD", of = PaymentGateway.class)
public class CardGateway implements PaymentGateway {
    @Override
    public String charge(int cents) {
        return "card charged " + cents;
    }
}
