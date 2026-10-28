package com.flagzen.acceptance.crossmodule.conditioned.impl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout;

/**
 * Acceptance support: a cross-module variant that declares its OWN dispatch order for
 * a target feature whose own module declares none.
 *
 * <p>PREMIUM is a value {@link CrossModuleCheckout} declares and no other module
 * implements, so this class adds no claim any other scenario depends on. The
 * {@code order} attribute is the subject of the oracle: without it this contribution
 * would be perfectly admissible, and the scenario would observe nothing.
 */
@Variant(value = "PREMIUM", of = CrossModuleCheckout.class, order = 5)
public class PremiumConditionedCrossModuleCheckout implements CrossModuleCheckout {

    @Override
    public String execute() {
        return "PremiumConditionedCrossModuleCheckout";
    }
}
