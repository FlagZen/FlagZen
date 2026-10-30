package com.flagzen.examples.composition;

import com.flagzen.Variant;

@Variant(value = "WALLET", of = PaymentGateway.class)
public class WalletGateway implements PaymentGateway {
    @Override
    public String charge(int cents) {
        return "wallet charged " + cents;
    }
}
