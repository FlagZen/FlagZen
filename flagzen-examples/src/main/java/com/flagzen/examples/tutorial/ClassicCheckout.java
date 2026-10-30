package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(value = "CLASSIC", of = CheckoutFlow.class)
public class ClassicCheckout implements CheckoutFlow {
    @Override
    public String processCheckout(double cartTotal) {
        // Classic checkout: collect email, address, payment
        // Lots of form fields, many steps
        double taxRate = 0.08;
        double tax = cartTotal * taxRate;
        double total = cartTotal + tax;

        return "CLASSIC CHECKOUT: "
            + "Cart $" + cartTotal
            + " + tax $" + String.format("%.2f", tax)
            + " = Total $" + String.format("%.2f", total)
            + " | Sent confirmation to email";
    }
}
