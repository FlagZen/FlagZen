package com.flagzen.examples.howto.conditions;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-cond-pricing-tier", type = FeatureType.INT)
public interface PricingStrategy {
    String calculate();
}
