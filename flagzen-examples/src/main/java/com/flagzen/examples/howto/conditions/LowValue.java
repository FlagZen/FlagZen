package com.flagzen.examples.howto.conditions;

import java.util.function.IntPredicate;

public class LowValue implements IntPredicate {
    @Override
    public boolean test(int value) {
        return value < 10;
    }
}
