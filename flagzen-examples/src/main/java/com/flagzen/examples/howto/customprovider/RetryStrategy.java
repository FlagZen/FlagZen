package com.flagzen.examples.howto.customprovider;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-custom-retries", type = FeatureType.INT)
public interface RetryStrategy {
    int maxRetries();
}
