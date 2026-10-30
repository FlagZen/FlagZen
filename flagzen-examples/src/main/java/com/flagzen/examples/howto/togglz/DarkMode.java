package com.flagzen.examples.howto.togglz;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "DARK_MODE", type = FeatureType.BOOLEAN)
public interface DarkMode {
    String theme();
}
