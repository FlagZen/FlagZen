package com.flagzen.acceptance.crossmodule.ordered.api;

import com.flagzen.Feature;

/**
 * Acceptance support: a feature whose own module declares an ORDERED variant, so the
 * processor bakes its variants and predicates into its generated proxy and the proxy
 * never reads a variant map.
 *
 * <p>Self-contained on purpose: it never touches
 * {@code com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout}, whose map-based
 * merge is already observed by the cross-module dispatch oracle.
 *
 * <p>Default {@code EXCEPTION} fallback, so a variant that can never be reached
 * surfaces as a refusal rather than as a silent default.
 *
 * <p>It declares NO {@code Variant} enum, and that is load-bearing. An enum would
 * draw two other rules onto this feature — the admission of an undeclared value and
 * the startup completeness report — and either could stop the scenario before the
 * condition-ordered limitation is ever reached, leaving the oracle green for a rule
 * it was not written about.
 */
@Feature("ordered-cross-module-checkout")
public interface OrderedCrossModuleCheckout {

    String execute();
}
