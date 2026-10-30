package com.flagzen.examples.howto.conditions;

import com.flagzen.Condition;
import com.flagzen.Variant;

@Variant(when = @Condition(matches = HighRetryRange.class), of = RetryStrategy.class, order = 2)
public class AggressiveRetry implements RetryStrategy {
    @Override
    public String execute() { return "retry aggressively"; }
}
