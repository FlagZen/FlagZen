package com.flagzen.examples.tutorial;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "dark-mode", type = FeatureType.BOOLEAN)
public interface DarkMode {
    String theme();
}
