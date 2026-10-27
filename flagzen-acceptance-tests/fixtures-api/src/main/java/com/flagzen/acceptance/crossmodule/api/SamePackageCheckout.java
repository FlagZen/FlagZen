package com.flagzen.acceptance.crossmodule.api;

import com.flagzen.Feature;

/**
 * Acceptance support: a feature whose only variant implementation is a top-level
 * package-private class declared in THIS same package. Self-contained on purpose:
 * it never touches {@link CrossModuleCheckout}, whose declared-but-unimplemented
 * value set is already observed by the cross-module oracle.
 *
 * <p>Default {@code EXCEPTION} fallback, so an unreachable variant surfaces as a
 * refusal rather than as a silent default.
 */
@Feature("same-package-checkout")
public interface SamePackageCheckout {

    String execute();

    /** Declared variant values for this feature. */
    enum Variant {
        CLASSIC
    }
}
