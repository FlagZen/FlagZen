package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(value = "PREMIUM", of = CheckoutFlow.class)
public class PremiumCheckout implements CheckoutFlow {
    @Override
    public String processCheckout(double cartTotal) {
        // Premium checkout: no tax, free shipping, concierge
        double premiumDiscount = cartTotal * 0.10; // 10% loyalty discount
        double total = cartTotal - premiumDiscount;

        return "PREMIUM CHECKOUT: "
            + "Cart $" + cartTotal
            + " - loyalty discount $" + String.format("%.2f", premiumDiscount)
            + " = Total $" + String.format("%.2f", total)
            + " | Free shipping | Concierge support available";
    }
}
