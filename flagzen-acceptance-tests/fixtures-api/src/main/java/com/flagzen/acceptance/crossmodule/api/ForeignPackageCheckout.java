package com.flagzen.acceptance.crossmodule.api;

import com.flagzen.Feature;

/**
 * Acceptance support: a feature whose only variant implementation is a top-level
 * PACKAGE-PRIVATE class compiled in a DIFFERENT module and a different package.
 *
 * <p>Self-contained on purpose. Implementing one of {@link CrossModuleCheckout}'s
 * declared values instead would change the diagnostics and the
 * declared-but-unimplemented value set that the cross-module oracle already
 * observes, and this feature's promise would become entangled with that one.
 *
 * <p>Default {@code EXCEPTION} fallback, so a variant that cannot be reached
 * surfaces as a refusal rather than as a silent default.
 */
@Feature("foreign-package-checkout")
public interface ForeignPackageCheckout {

    String execute();

    /** Declared variant values for this feature. */
    enum Variant {
        CLASSIC
    }
}
