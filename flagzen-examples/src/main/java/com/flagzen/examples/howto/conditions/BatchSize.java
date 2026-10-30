package com.flagzen.examples.howto.conditions;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-cond-batch-size", type = FeatureType.INT)
public interface BatchSize {
    String mode();
}
