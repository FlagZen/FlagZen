package com.flagzen.benchmarks.fixtures;

import com.flagzen.Variant;

/**
 * Benchmark fixture: exact-match variant for flag value {@code STREAMLINED}.
 */
@Variant(value = "STREAMLINED", of = CheckoutFlow.class)
public class StreamlinedCheckout implements CheckoutFlow {
    @Override
    public String execute() {
        return "streamlined";
    }
}
