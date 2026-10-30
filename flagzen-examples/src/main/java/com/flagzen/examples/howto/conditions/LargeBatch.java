package com.flagzen.examples.howto.conditions;

import com.flagzen.Condition;
import com.flagzen.Variant;

@Variant(when = @Condition(notMatches = LowValue.class), of = BatchSize.class, order = 1)
public class LargeBatch implements BatchSize {
    @Override
    public String mode() { return "large batch"; }
}
