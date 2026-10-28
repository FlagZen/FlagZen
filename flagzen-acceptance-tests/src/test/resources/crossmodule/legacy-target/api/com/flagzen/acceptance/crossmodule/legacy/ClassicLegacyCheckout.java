package com.flagzen.acceptance.crossmodule.legacy;

import com.flagzen.Variant;

/**
 * Fixture fact: the variant this published module owns itself, baked into its
 * hand-written metadata's variant map.
 *
 * <p>The {@code @Variant} annotation is inert here -- this module is compiled with
 * processing off -- and is kept because that is what the source of such a module really
 * looked like. What makes this class reachable at runtime is the hand-written metadata,
 * not the annotation.
 */
@Variant(value = "CLASSIC", of = LegacyCheckout.class)
public class ClassicLegacyCheckout implements LegacyCheckout {

    @Override
    public String execute() {
        return "classic";
    }
}
