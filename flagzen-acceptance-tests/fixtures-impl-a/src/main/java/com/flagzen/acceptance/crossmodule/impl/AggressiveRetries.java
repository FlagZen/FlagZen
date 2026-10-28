package com.flagzen.acceptance.crossmodule.impl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.api.CrossModuleRetries;

/**
 * Acceptance support: the variant an INT flag value of 5 selects, compiled in a module
 * the feature's own module does not depend on and cannot see.
 */
@Variant(intValue = 5, of = CrossModuleRetries.class)
public class AggressiveRetries implements CrossModuleRetries {

    @Override
    public int attempts() {
        return 5;
    }

    @Override
    public String handledBy() {
        return "AggressiveRetries";
    }
}
