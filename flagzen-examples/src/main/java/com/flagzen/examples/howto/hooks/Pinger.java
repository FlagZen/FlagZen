package com.flagzen.examples.howto.hooks;

import com.flagzen.FallbackStrategy;
import com.flagzen.Feature;

@Feature(value = "howto-hooks-pinger", fallback = FallbackStrategy.NOOP)
public interface Pinger {
    String ping();
}
