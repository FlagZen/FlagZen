package com.flagzen.togglz;

import org.togglz.core.Feature;
import org.togglz.core.manager.FeatureManager;

import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Case-insensitive lookup cache for Togglz {@link Feature} instances.
 *
 * <p>Builds a mapping lazily on first call from {@code FeatureManager.getFeatures()},
 * keyed by the normalized feature name: upper-cased, with {@code -} mapped to {@code _}.
 * Kebab-case keys such as {@code checkout-flow} therefore resolve to the Togglz enum
 * constant {@code CHECKOUT_FLOW}.
 */
final class FeatureLookup {

    private final FeatureManager featureManager;
    private volatile ConcurrentHashMap<String, Feature> cache;

    private FeatureLookup(FeatureManager featureManager) {
        this.featureManager = featureManager;
    }

    /**
     * Creates a new lookup backed by the given feature manager.
     *
     * @param featureManager the Togglz feature manager providing registered features
     * @return a new {@link FeatureLookup}
     */
    static FeatureLookup create(FeatureManager featureManager) {
        return new FeatureLookup(featureManager);
    }

    /**
     * Resolves a feature by key, case-insensitively and treating {@code -} as {@code _}.
     *
     * @param key the feature key to look up
     * @return the matching feature, or empty if not registered
     */
    Optional<Feature> resolve(String key) {
        return Optional.ofNullable(ensureCache().get(normalize(key)));
    }

    private ConcurrentHashMap<String, Feature> ensureCache() {
        if (cache == null) {
            synchronized (this) {
                if (cache == null) {
                    ConcurrentHashMap<String, Feature> map = new ConcurrentHashMap<>();
                    for (Feature feature : featureManager.getFeatures()) {
                        map.put(normalize(feature.name()), feature);
                    }
                    cache = map;
                }
            }
        }
        return cache;
    }

    private static String normalize(String name) {
        return name.toUpperCase(Locale.ROOT).replace('-', '_');
    }
}
