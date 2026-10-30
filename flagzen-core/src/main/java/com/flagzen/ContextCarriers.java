package com.flagzen;

/**
 * Selects the {@link ContextCarrier} for this runtime. This is the one class a carrier
 * swap replaces (ADR-012).
 */
final class ContextCarriers {

    private ContextCarriers() {
        // selector
    }

    /**
     * Returns the carrier for this runtime.
     *
     * @return the {@link ThreadLocal}-backed carrier, on every supported JDK today
     */
    static ContextCarrier select() {
        return new ThreadLocalContextCarrier();
    }
}
