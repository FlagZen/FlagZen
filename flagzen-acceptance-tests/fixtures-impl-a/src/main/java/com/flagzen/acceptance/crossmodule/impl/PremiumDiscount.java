package com.flagzen.acceptance.crossmodule.impl;

import com.flagzen.CloseTo;
import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.api.CrossModuleDiscount;

/**
 * Acceptance support: the variant a DOUBLE flag value of 0.25 selects, compiled in a
 * module the feature's own module does not depend on and cannot see.
 */
@Variant(doubleValue = @CloseTo(0.25), of = CrossModuleDiscount.class)
public class PremiumDiscount implements CrossModuleDiscount {

    @Override
    public double rate() {
        return 0.25;
    }

    @Override
    public String handledBy() {
        return "PremiumDiscount";
    }
}
