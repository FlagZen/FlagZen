package com.flagzen.examples.howto.conditions;

import com.flagzen.Variant;

@Variant(intValue = 3, of = RetryStrategy.class, order = 1)
public class ConservativeRetry implements RetryStrategy {
    @Override
    public String execute() { return "retry up to 3 times"; }
}
