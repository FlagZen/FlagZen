package com.example.api;

import com.flagzen.Feature;
import com.flagzen.FallbackStrategy;

@Feature(value = "cross-module-fallback", fallback = FallbackStrategy.REQUIRED)
public interface Fallbackable {
    String execute();
}
