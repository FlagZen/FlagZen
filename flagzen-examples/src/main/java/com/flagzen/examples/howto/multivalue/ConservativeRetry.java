package com.flagzen.examples.howto.multivalue;

import com.flagzen.Variant;

@Variant(intValue = {3, 5, 7}, of = RetryStrategy.class)
public class ConservativeRetry implements RetryStrategy {
    @Override
    public int getMaxRetries() { return 3; }
}
