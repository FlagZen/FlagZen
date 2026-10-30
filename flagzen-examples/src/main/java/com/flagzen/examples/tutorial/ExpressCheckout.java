package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(value = "EXPRESS", of = CheckoutFlow.class)
public class ExpressCheckout implements CheckoutFlow {
    @Override
    public String processCheckout(double cartTotal) {
        // Express checkout: only for logged-in users with saved payment
        // Requires prior checkout attempt
        double total = cartTotal * 1.08; // standard tax

        return "EXPRESS CHECKOUT: "
            + "Cart $" + cartTotal
            + " (with tax) = Total $" + String.format("%.2f", total)
            + " | Instant approval | 30 minute pickup";
    }
}
