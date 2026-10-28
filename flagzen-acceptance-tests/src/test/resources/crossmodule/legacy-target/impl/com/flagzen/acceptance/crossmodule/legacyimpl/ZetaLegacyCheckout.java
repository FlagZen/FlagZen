package com.flagzen.acceptance.crossmodule.legacyimpl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.legacy.LegacyCheckout;

/**
 * Fixture fact: the second of TWO variants contributed from two different modules to the
 * same feature whose own module was compiled by an older FlagZen.
 *
 * <p>Its simple name sorts AFTER {@link AlphaLegacyCheckout}, while the scenario puts its
 * module on the class path FIRST -- see that class for why the opposition matters.
 *
 * <p>It contributes a DIFFERENT flag value from Alpha, so the two contributions cannot
 * collide with each other: the only problem either of them carries is the one under test,
 * a target whose metadata is too old to be checked.
 */
@Variant(value = "ZETA", of = LegacyCheckout.class)
public class ZetaLegacyCheckout implements LegacyCheckout {

    @Override
    public String execute() {
        return "zeta-from-other-module";
    }
}
