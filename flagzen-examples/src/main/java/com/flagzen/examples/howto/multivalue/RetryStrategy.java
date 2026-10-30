package com.flagzen.examples.howto.multivalue;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-mv-retry-level", type = FeatureType.INT)
public interface RetryStrategy {
    int getMaxRetries();
}
