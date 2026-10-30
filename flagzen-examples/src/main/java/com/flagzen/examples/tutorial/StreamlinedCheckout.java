package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(value = "STREAMLINED", of = CheckoutFlow.class)
public class StreamlinedCheckout implements CheckoutFlow {
    @Override
    public String processCheckout(double cartTotal) {
        // Streamlined checkout: fewer steps, uses saved address
        // Assumes user is logged in and has a saved address
        double taxRate = 0.08;
        double tax = cartTotal * taxRate;
        double total = cartTotal + tax;

        return "STREAMLINED CHECKOUT: "
            + "Cart $" + cartTotal
            + " + tax $" + String.format("%.2f", tax)
            + " = Total $" + String.format("%.2f", total)
            + " | Using saved address | One-click approval";
    }
}
