package com.flagzen.benchmarks.fixtures;

import com.flagzen.Feature;

/**
 * Benchmark fixture: STRING-typed feature with exact-match (map-based) variants.
 * Mirrors the checkout-flow ramp scenario from the flagzen-hooks feature delta.
 */
@Feature("checkout-flow")
public interface CheckoutFlow {
    /**
     * Executes the checkout flow.
     *
     * @return the name of the serving variant
     */
    String execute();
}
