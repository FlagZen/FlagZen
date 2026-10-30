package com.flagzen.examples.howto.typed;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-typed-discount-rate", type = FeatureType.DOUBLE)
public interface Discount {
    double rate();
}
