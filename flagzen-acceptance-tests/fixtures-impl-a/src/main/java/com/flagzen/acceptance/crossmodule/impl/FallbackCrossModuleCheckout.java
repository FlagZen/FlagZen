package com.flagzen.acceptance.crossmodule.impl;

import com.flagzen.DefaultVariant;
import com.flagzen.acceptance.crossmodule.api.CrossModuleFallback;

/**
 * Acceptance support: the default variant of {@link CrossModuleFallback}, compiled in a
 * module the feature's own module cannot see. The feature interface arrives here as a
 * compiled class file on the class path, which is exactly the cross-module compilation
 * shape under test.
 */
@DefaultVariant(of = CrossModuleFallback.class)
public class FallbackCrossModuleCheckout implements CrossModuleFallback {

    @Override
    public String execute() {
        return "FallbackCrossModuleCheckout";
    }
}
