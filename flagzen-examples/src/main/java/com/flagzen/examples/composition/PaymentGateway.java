package com.flagzen.examples.composition;

import com.flagzen.Feature;

/** Inner feature of the composition example, used by {@link ExpressCheckout}. */
@Feature("payment-gateway")
public interface PaymentGateway {

    enum Variant { CARD, WALLET }

    String charge(int cents);
}
