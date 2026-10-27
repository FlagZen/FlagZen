package com.flagzen.acceptance.crossmodule.api;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

/**
 * Acceptance support: a BOOLEAN-typed feature interface published by a module that cannot
 * see its variant implementations.
 */
@Feature(value = "cross-module-beta-gate", type = FeatureType.BOOLEAN)
public interface CrossModuleBetaGate {

    /** Returns the name of the variant the gate selected. */
    String decide();

    /**
     * Returns the simple name of the variant class that handled the call.
     *
     * <p>The feature's own typed getter proves SOMETHING handled the dispatch; this
     * method is what makes WHICH implementation handled it observable through the
     * public interface, which is the promise a cross-module oracle has to read.
     */
    String handledBy();
}
