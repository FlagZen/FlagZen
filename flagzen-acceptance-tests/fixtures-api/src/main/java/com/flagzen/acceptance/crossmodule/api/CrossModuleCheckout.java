package com.flagzen.acceptance.crossmodule.api;

import com.flagzen.Feature;

/**
 * Acceptance support: a feature interface published by a module that cannot see
 * its variant implementations. No {@code @Variant} class exists in this module's
 * own compilation; every implementation arrives from a separate module.
 */
@Feature("cross-module-checkout")
public interface CrossModuleCheckout {

    String execute();

    /** Declared variant values for this feature. */
    enum Variant {
        STREAMLINED,
        CLASSIC,
        PREMIUM
    }
}
