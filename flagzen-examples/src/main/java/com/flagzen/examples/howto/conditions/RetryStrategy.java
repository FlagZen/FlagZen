package com.flagzen.examples.howto.conditions;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-cond-max-retries", type = FeatureType.INT)
public interface RetryStrategy {
    String execute();
}
