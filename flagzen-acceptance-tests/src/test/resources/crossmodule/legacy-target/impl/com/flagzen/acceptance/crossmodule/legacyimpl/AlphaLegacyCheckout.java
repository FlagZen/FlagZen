package com.flagzen.acceptance.crossmodule.legacyimpl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.legacy.LegacyCheckout;

/**
 * Fixture fact: one of TWO variants contributed from two different modules to the same
 * feature whose own module was compiled by an older FlagZen.
 *
 * <p>Its simple name sorts BEFORE {@link ZetaLegacyCheckout}, while the scenario puts its
 * module on the class path AFTER Zeta's. That opposition is the whole point of this
 * fixture: a refusal that merely echoed discovery order would name the two contributors
 * the other way round, so the sorted-order promise cannot be satisfied by accident.
 */
@Variant(value = "ALPHA", of = LegacyCheckout.class)
public class AlphaLegacyCheckout implements LegacyCheckout {

    @Override
    public String execute() {
        return "alpha-from-other-module";
    }
}
