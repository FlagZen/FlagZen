package com.flagzen.benchmarks.fixtures;

import com.flagzen.Variant;

/**
 * Benchmark fixture: exact-match INT variant, first in dispatch order.
 */
@Variant(intValue = 3, of = RetryPolicy.class, order = 1)
public class ConservativeRetry implements RetryPolicy {
    @Override
    public int maxRetries() {
        return 3;
    }
}
