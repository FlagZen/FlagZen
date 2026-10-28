package com.flagzen.benchmarks.fixtures;

import com.flagzen.Condition;
import com.flagzen.Variant;

/**
 * Benchmark fixture: condition-guarded variant, second in dispatch order.
 * Dispatching to this variant exercises the ordered walk plus predicate evaluation.
 */
@Variant(when = @Condition(matches = HighRetryRange.class), of = RetryPolicy.class, order = 2)
public class AggressiveRetry implements RetryPolicy {
    @Override
    public int maxRetries() {
        return 10;
    }
}
