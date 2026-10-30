package com.flagzen.examples.howto.typed.ordered;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "howto-typed-ordered-discount-rate", type = FeatureType.DOUBLE)
public interface Discount {
    double rate();
}
