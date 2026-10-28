package com.flagzen.acceptance.crossmodule.legacy;

import com.flagzen.Feature;

/**
 * Fixture fact: a feature interface PUBLISHED by a module that was compiled by an older
 * FlagZen -- one that generated no metadata of version 3.
 *
 * <p>This source is compiled with annotation processing OFF, so nothing here is
 * generated: the metadata beside it is hand-written and reports version 2. That is
 * exactly what a module built by FlagZen 1.1.x shipped, and it is the only way to
 * produce that shape, because a processed compilation would emit a second metadata
 * claiming this same feature type.
 */
@Feature("legacy-checkout")
public interface LegacyCheckout {

    String execute();

    enum Variant {
        CLASSIC,
        STREAMLINED,
        ALPHA,
        ZETA
    }
}
