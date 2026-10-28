package com.example.api;

import com.flagzen.FallbackStrategy;
import com.flagzen.Feature;

@SuppressWarnings("flagzen:cross-module-variants")
@Feature(value = "plan-tier", fallback = FallbackStrategy.REQUIRED)
public interface PlanTier {
    enum Variant { BASIC, PREMIUM }
    String render();
}
