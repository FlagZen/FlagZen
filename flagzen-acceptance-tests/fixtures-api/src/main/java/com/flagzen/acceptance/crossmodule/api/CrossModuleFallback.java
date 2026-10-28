package com.flagzen.acceptance.crossmodule.api;

import com.flagzen.FallbackStrategy;
import com.flagzen.Feature;

/**
 * Acceptance support: a feature interface published by a module that owns neither a
 * {@code @Variant} nor a {@code @DefaultVariant} of its own. Its fallback is REQUIRED,
 * so every flag value must reach an implementation; the only candidate on the classpath
 * is the default contributed by a separate module.
 *
 * <p>No {@code Variant} enum is declared: this fixture is about the fallback slot, and a
 * declared-but-unimplemented value would additionally exercise the completeness report,
 * which belongs to a different oracle.
 */
@Feature(value = "cross-module-fallback", fallback = FallbackStrategy.REQUIRED)
public interface CrossModuleFallback {

    String execute();
}
