package com.flagzen.hooks.bounded;

import com.flagzen.Condition;
import com.flagzen.Variant;

import java.util.function.IntPredicate;

/**
 * Test fixtures: the three ordered variants of {@link RequestQuota} -- an exact value,
 * a value-carrying condition and a condition-only variant -- and their predicates.
 */
public final class QuotaVariants {

    private QuotaVariants() {
    }

    /** Matches every quota of 100 and above. */
    public static class AtLeast100 implements IntPredicate {
        @Override
        public boolean test(int value) {
            return value >= 100;
        }
    }

    /** Matches every non-negative quota. */
    public static class NonNegative implements IntPredicate {
        @Override
        public boolean test(int value) {
            return value >= 0;
        }
    }

    /** Exact-value variant for a quota of 10. */
    @Variant(intValue = 10, of = RequestQuota.class, order = 1)
    public static class Low implements RequestQuota {
        @Override
        public String tier() {
            return "low";
        }
    }

    /** Value-carrying condition variant: matches an unbounded range, reported as 100. */
    @Variant(intValue = 100, of = RequestQuota.class, when = @Condition(matches = AtLeast100.class), order = 2)
    public static class High implements RequestQuota {
        @Override
        public String tier() {
            return "high";
        }
    }

    /** Condition-only variant: declares no value, reported by its class name. */
    @Variant(of = RequestQuota.class, when = @Condition(notMatches = NonNegative.class), order = 3)
    public static class Unlimited implements RequestQuota {
        @Override
        public String tier() {
            return "unlimited";
        }
    }
}
