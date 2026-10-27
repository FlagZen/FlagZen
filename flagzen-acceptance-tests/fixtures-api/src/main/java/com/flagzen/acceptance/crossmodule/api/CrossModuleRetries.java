package com.flagzen.acceptance.crossmodule.api;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

/**
 * Acceptance support: an INT-typed feature interface published by a module that cannot
 * see its variant implementations. No {@code @Variant} class exists in this module's own
 * compilation, so every implementation arrives from a separate module.
 */
@Feature(value = "cross-module-retries", type = FeatureType.INT)
public interface CrossModuleRetries {

    /** Returns the number of attempts the active variant performs. */
    int attempts();

    /**
     * Returns the simple name of the variant class that handled the call.
     *
     * <p>The feature's own typed getter proves SOMETHING handled the dispatch; this
     * method is what makes WHICH implementation handled it observable through the
     * public interface, which is the promise a cross-module oracle has to read.
     */
    String handledBy();
}
