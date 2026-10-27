package com.flagzen.acceptance.crossmodule.impl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.api.CrossModuleBetaGate;

/**
 * Acceptance support: the variant a BOOLEAN flag value of true selects, compiled in a
 * module the feature's own module does not depend on and cannot see.
 */
@Variant(booleanValue = "true", of = CrossModuleBetaGate.class)
public class BetaEnabled implements CrossModuleBetaGate {

    @Override
    public String decide() {
        return "BetaEnabled";
    }

    @Override
    public String handledBy() {
        return "BetaEnabled";
    }
}
