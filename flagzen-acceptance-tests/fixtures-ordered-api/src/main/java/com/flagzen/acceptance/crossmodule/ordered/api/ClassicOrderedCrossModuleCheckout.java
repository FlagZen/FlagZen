package com.flagzen.acceptance.crossmodule.ordered.api;

import com.flagzen.Variant;

/**
 * Acceptance support: the CLASSIC variant of {@link OrderedCrossModuleCheckout},
 * declared in the feature's OWN module with an explicit dispatch {@code order}.
 *
 * <p>The {@code order} attribute is the subject of the oracle, not decoration:
 * removing it would make the feature map-based and every condition-ordered scenario
 * would observe nothing. It is also what makes this class the IGNORE-WHEN-VISIBLE
 * case — it is already baked into the feature's own proxy, so the contribution it
 * also emits must be dropped in silence rather than refused.
 */
@Variant(value = "CLASSIC", of = OrderedCrossModuleCheckout.class, order = 1)
public class ClassicOrderedCrossModuleCheckout implements OrderedCrossModuleCheckout {

    @Override
    public String execute() {
        return "ClassicOrderedCrossModuleCheckout";
    }
}
