package com.flagzen.acceptance.fixtures;

/**
 * Test fixture: variant activated when payment-retry flag = STANDARD.
 */
public class StandardPaymentRetry implements PaymentRetry {

    @Override
    public String execute() {
        return "StandardPaymentRetry";
    }
}
