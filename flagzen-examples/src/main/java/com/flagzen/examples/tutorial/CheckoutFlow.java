package com.flagzen.examples.tutorial;

import com.flagzen.Feature;

@Feature("checkout-flow")
public interface CheckoutFlow {
    /**
     * Process a checkout for the given cart total.
     * Returns a summary of what happened.
     */
    String processCheckout(double cartTotal);
}
