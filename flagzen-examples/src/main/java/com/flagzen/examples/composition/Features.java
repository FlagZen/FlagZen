package com.flagzen.examples.composition;

import com.flagzen.FeatureDispatcher;

import java.util.Objects;

/**
 * Application-owned access point to the one {@link FeatureDispatcher}, for code
 * that FlagZen instantiates itself and therefore cannot receive it as a
 * constructor parameter: variants.
 */
public final class Features {

    private static volatile FeatureDispatcher dispatcher;

    private Features() {
    }

    /** Installs the dispatcher; call once at startup, before the first dispatch. */
    public static void use(FeatureDispatcher featureDispatcher) {
        dispatcher = Objects.requireNonNull(featureDispatcher, "featureDispatcher");
    }

    /** Resolves a feature through the installed dispatcher. */
    public static <T> T resolve(Class<T> featureType) {
        FeatureDispatcher current = dispatcher;
        if (current == null) {
            throw new IllegalStateException("Features.use(dispatcher) was not called before the first dispatch");
        }
        return current.resolve(featureType);
    }
}
