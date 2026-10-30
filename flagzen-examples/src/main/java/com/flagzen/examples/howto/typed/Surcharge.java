package com.flagzen.examples.howto.typed;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-typed-surcharge", type = FeatureType.DOUBLE)
public interface Surcharge {
    double rate();
}
