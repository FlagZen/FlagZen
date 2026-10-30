package com.flagzen.examples.howto.typed;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-typed-max-retries", type = FeatureType.INT)
public interface RetryStrategy {
    int getMaxRetries();
}
