package com.flagzen.examples.howto.conditions;

import java.util.function.IntPredicate;

public class EnterpriseTier implements IntPredicate {
    @Override
    public boolean test(int value) {
        return value >= 1000;
    }
}
