package com.example.dup;

import com.flagzen.Feature;
import com.flagzen.FallbackStrategy;

@Feature(value = "dup-default", fallback = FallbackStrategy.REQUIRED)
public interface LocalFeature {
    String execute();
}
