package com.flagzen.benchmarks.fixtures;

import java.util.function.IntPredicate;

/**
 * Benchmark fixture: condition predicate matching retry counts of 7 or more.
 */
public class HighRetryRange implements IntPredicate {
    @Override
    public boolean test(int value) {
        return value >= 7;
    }
}
