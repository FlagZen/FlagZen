package com.flagzen.benchmarks.fixtures;

import com.flagzen.Variant;

/**
 * Benchmark fixture: exact-match variant for flag value {@code CLASSIC}.
 */
@Variant(value = "CLASSIC", of = CheckoutFlow.class)
public class ClassicCheckout implements CheckoutFlow {
    @Override
    public String execute() {
        return "classic";
    }
}
