package com.flagzen.examples.howto.evaluationcontext;

import com.flagzen.Variant;

@Variant(value = "STANDARD", of = CheckoutFlow.class)
public class StandardCheckout implements CheckoutFlow {
    @Override
    public String execute() { return "standard"; }
}
