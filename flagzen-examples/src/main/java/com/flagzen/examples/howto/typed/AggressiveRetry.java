package com.flagzen.examples.howto.typed;

import com.flagzen.Variant;

@Variant(intValue = 10, of = RetryStrategy.class)
public class AggressiveRetry implements RetryStrategy {
    @Override
    public int getMaxRetries() { return 10; }
}
