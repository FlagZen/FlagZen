package com.flagzen.examples.composition;

import com.flagzen.Variant;

/**
 * A variant that uses another feature. FlagZen creates variants with their
 * no-arg constructor, so the variant reaches the inner feature through the
 * application's {@link Features} holder instead of a constructor parameter.
 */
@Variant(value = "EXPRESS", of = Checkout.class)
public class ExpressCheckout implements Checkout {

    private final PaymentGateway gateway = Features.resolve(PaymentGateway.class);

    @Override
    public String pay(int cents) {
        return "express: " + gateway.charge(cents);
    }
}
