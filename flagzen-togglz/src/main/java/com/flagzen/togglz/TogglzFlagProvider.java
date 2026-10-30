package com.flagzen.togglz;

import com.flagzen.EvaluationContext;
import com.flagzen.spi.FlagProvider;
import org.togglz.core.Feature;
import org.togglz.core.manager.FeatureManager;
import org.togglz.core.repository.FeatureState;

import java.util.Optional;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Logger;

/**
 * A {@link FlagProvider} that delegates flag resolution to the Togglz feature toggle library.
 *
 * <p>This adapter bridges FlagZen's typed flag resolution with Togglz's feature management.
 * Boolean flags are resolved via {@code FeatureManager.isActive(Feature)}, so activation strategies
 * (username, gradual rollout) and the configured {@code UserProvider} apply.
 *
 * <p>String and numeric values come from the strategy parameter {@code "value"}. A feature that is
 * not active serves nothing: {@code getString} (and the numeric getters parsed from it) is empty and
 * FlagZen applies its fallback. An active feature without the parameter serves {@code "true"}.
 *
 * <p>Feature key lookup is case-insensitive. Keys are matched against registered Togglz
 * feature names using locale-independent upper-case comparison.
 *
 * <p>Usage:
 * <pre>{@code
 * FeatureManager manager = ...;
 * FlagProvider provider = TogglzFlagProvider.create(manager);
 * Optional<Boolean> enabled = provider.getBoolean("DARK_MODE");
 * }</pre>
 */
public final class TogglzFlagProvider implements FlagProvider {

    private static final Logger LOGGER = Logger.getLogger(TogglzFlagProvider.class.getName());

    private final FeatureManager featureManager;
    private final FeatureLookup featureLookup;
    private final AtomicBoolean contextWarningLogged = new AtomicBoolean(false);

    private TogglzFlagProvider(FeatureManager featureManager) {
        this.featureManager = featureManager;
        this.featureLookup = FeatureLookup.create(featureManager);
    }

    /**
     * Creates a provider using the given Togglz feature manager.
     *
     * @param featureManager the Togglz feature manager to delegate to
     * @return a new {@link TogglzFlagProvider}
     */
    public static TogglzFlagProvider create(FeatureManager featureManager) {
        return new TogglzFlagProvider(featureManager);
    }

    @Override
    public Optional<String> getString(String key) {
        Optional<Feature> feature = featureLookup.resolve(key);
        if (feature.isEmpty()) {
            return Optional.empty();
        }
        FeatureState state = featureManager.getFeatureState(feature.get());
        if (state == null) {
            return Optional.empty();
        }
        if (!featureManager.isActive(feature.get())) {
            return Optional.empty();
        }
        String parameter = state.getParameter("value");
        if (parameter != null && !parameter.isEmpty()) {
            return Optional.of(parameter);
        }
        return Optional.of("true");
    }

    @Override
    public Optional<Boolean> getBoolean(String key) {
        Optional<Feature> feature = featureLookup.resolve(key);
        if (feature.isEmpty()) {
            return Optional.empty();
        }
        FeatureState state = featureManager.getFeatureState(feature.get());
        if (state == null) {
            return Optional.empty();
        }
        return Optional.of(featureManager.isActive(feature.get()));
    }

    @Override
    public Optional<String> getString(String key, EvaluationContext context) {
        logContextWarning();
        return getString(key);
    }

    @Override
    public Optional<Boolean> getBoolean(String key, EvaluationContext context) {
        logContextWarning();
        return getBoolean(key);
    }

    private void logContextWarning() {
        if (contextWarningLogged.compareAndSet(false, true)) {
            LOGGER.info("TogglzFlagProvider does not support explicit EvaluationContext. "
                    + "Configure a Togglz UserProvider for user targeting.");
        }
    }
}
