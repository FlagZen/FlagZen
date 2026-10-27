package com.flagzen.acceptance.crossmodule.impl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout;

/**
 * Acceptance support: the STREAMLINED variant, compiled in a module the feature's
 * own module does not depend on and cannot see.
 */
@Variant(value = "STREAMLINED", of = CrossModuleCheckout.class)
public class StreamlinedCrossModuleCheckout implements CrossModuleCheckout {

    @Override
    public String execute() {
        return "StreamlinedCrossModuleCheckout";
    }
}
