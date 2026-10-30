package com.flagzen.examples.howto.customprovider;

import com.flagzen.Variant;

@Variant(intValue = 3, of = RetryStrategy.class)
public class ThreeRetries implements RetryStrategy {
    @Override
    public int maxRetries() { return 3; }
}
