package com.flagzen.examples.howto.customprovider;

import com.flagzen.Feature;

@Feature("howto-custom-checkout-flow")
public interface CheckoutFlow {
    String execute();
}
