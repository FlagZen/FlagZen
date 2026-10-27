package com.example.impl;

import com.example.api.OrderedCheckout;
import com.flagzen.Variant;

@Variant(value = "STREAMLINED", of = OrderedCheckout.class, order = 5)
public class StreamlinedOrderedCheckout implements OrderedCheckout {
    @Override
    public String name() {
        return "streamlined";
    }
}
