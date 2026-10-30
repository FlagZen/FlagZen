package com.flagzen.examples.howto.conditions;

import com.flagzen.DefaultVariant;

@DefaultVariant(of = RetryStrategy.class)
public class StandardRetry implements RetryStrategy {
    @Override
    public String execute() { return "standard retry logic"; }
}
