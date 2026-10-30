package com.flagzen.examples.composition;

import com.flagzen.Feature;

/**
 * Outer feature of the composition example: its {@code express} variant
 * uses a second feature, {@link PaymentGateway}, to take the payment.
 */
@Feature("checkout")
public interface Checkout {

    enum Variant { CLASSIC, EXPRESS }

    String pay(int cents);
}
