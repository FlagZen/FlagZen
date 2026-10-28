package com.flagzen.acceptance.crossmodule.impl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.api.ForeignPackageCheckout;

/**
 * Acceptance support: the CLASSIC variant of {@link ForeignPackageCheckout},
 * declared as a TOP-LEVEL PACKAGE-PRIVATE class in a module and a package that
 * the feature's own module can neither see nor depend on.
 *
 * <p>The missing {@code public} modifier is the subject of the oracle, not an
 * oversight: widening it to {@code public} would leave the scenario green while
 * observing nothing. Keep it package-private, keep it top-level — a nested class
 * is a different, rejected shape.
 */
@Variant(value = "CLASSIC", of = ForeignPackageCheckout.class)
class ClassicForeignPackageCheckout implements ForeignPackageCheckout {

    @Override
    public String execute() {
        return "classic-foreign-package";
    }
}
