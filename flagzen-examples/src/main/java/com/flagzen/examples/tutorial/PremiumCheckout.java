package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(value = "PREMIUM", of = CheckoutFlow.class)
public class PremiumCheckout implements CheckoutFlow {
    @Override
    public String processCheckout(double cartTotal) {
        // Premium checkout: no tax, free shipping, concierge
        double premiumDiscount = cartTotal * 0.10; // 10% loyalty discount
        double total = cartTotal - premiumDiscount;

        return "PREMIUM CHECKOUT: Cart $%s - loyalty discount $%.2f = Total $%.2f | Free shipping | Concierge support available"
            .formatted(cartTotal, premiumDiscount, total);
    }
}
