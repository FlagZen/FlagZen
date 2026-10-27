package com.example.impl;

import com.example.api.CheckoutFlow;
import com.flagzen.Variant;

@Variant(of = CheckoutFlow.class, value = "STREAMLINED")
class StreamlinedCheckout implements CheckoutFlow {
    @Override public String execute() { return "streamlined"; }
}
