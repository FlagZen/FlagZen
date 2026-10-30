package com.flagzen.examples.howto.typed;

import com.flagzen.Variant;

@Variant(intValue = 3, of = RetryStrategy.class)
public class ConservativeRetry implements RetryStrategy {
    @Override
    public int getMaxRetries() { return 3; }
}
