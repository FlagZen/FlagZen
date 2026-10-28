package com.flagzen.benchmarks.fixtures;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

/**
 * Benchmark fixture: INT-typed feature dispatched through ordered variants,
 * including a {@code @Condition}-guarded variant (ordered dispatch path).
 */
@Feature(value = "max-retries", type = FeatureType.INT)
public interface RetryPolicy {
    /**
     * Returns the maximum number of retries.
     *
     * @return the retry limit of the serving variant
     */
    int maxRetries();
}
