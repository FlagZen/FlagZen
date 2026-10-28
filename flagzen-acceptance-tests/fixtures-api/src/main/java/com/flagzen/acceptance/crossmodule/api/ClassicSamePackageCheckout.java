package com.flagzen.acceptance.crossmodule.api;

import com.flagzen.Variant;

/**
 * Acceptance support: the CLASSIC variant of {@link SamePackageCheckout}, declared
 * as a TOP-LEVEL PACKAGE-PRIVATE class in the feature's own package.
 *
 * <p>The missing {@code public} modifier is the subject of the oracle, not an
 * oversight: widening it to {@code public} would make the scenario pass while
 * observing nothing. Keep it package-private and keep it top-level — a nested
 * class is a different, rejected shape.
 */
@Variant(value = "CLASSIC", of = SamePackageCheckout.class)
class ClassicSamePackageCheckout implements SamePackageCheckout {

    @Override
    public String execute() {
        return "ClassicSamePackageCheckout";
    }
}
