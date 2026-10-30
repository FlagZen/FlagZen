package com.flagzen.examples.howto.launchdarkly;

import com.flagzen.Feature;

@Feature("howto-ld-checkout-flow")
public interface CheckoutFlow {
    String execute();
}
