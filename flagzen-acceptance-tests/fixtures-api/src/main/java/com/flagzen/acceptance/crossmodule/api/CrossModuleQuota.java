package com.flagzen.acceptance.crossmodule.api;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

/**
 * Acceptance support: a LONG-typed feature interface published by a module that cannot
 * see its variant implementations.
 */
@Feature(value = "cross-module-quota", type = FeatureType.LONG)
public interface CrossModuleQuota {

    /** Returns the quota the active variant grants. */
    long limit();

    /**
     * Returns the simple name of the variant class that handled the call.
     *
     * <p>The feature's own typed getter proves SOMETHING handled the dispatch; this
     * method is what makes WHICH implementation handled it observable through the
     * public interface, which is the promise a cross-module oracle has to read.
     */
    String handledBy();
}
