package com.flagzen.acceptance.crossmodule.ordered.impl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.ordered.api.OrderedCrossModuleCheckout;

/**
 * Acceptance support: a plain valued variant of a CONDITION-ORDERED feature, compiled
 * in a module the feature's own module cannot see.
 *
 * <p>It declares neither {@code order} nor {@code when}: the only thing wrong with it
 * is the TARGET. That isolates the target-side half of the refusal rule from the
 * contributor-side half, which
 * {@code com.flagzen.acceptance.crossmodule.conditioned.impl.PremiumConditionedCrossModuleCheckout}
 * observes instead.
 */
@Variant(value = "STREAMLINED", of = OrderedCrossModuleCheckout.class)
public class StreamlinedOrderedCrossModuleCheckout implements OrderedCrossModuleCheckout {

    @Override
    public String execute() {
        return "StreamlinedOrderedCrossModuleCheckout";
    }
}
