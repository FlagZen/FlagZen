package com.flagzen.internal;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagContext;
import com.flagzen.FlagZenException;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import com.flagzen.spi.HookFailureHandler;

import com.flagzen.spi.ContextAccessor;

import java.util.Comparator;
import java.util.List;
import java.util.ServiceLoader;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/**
 * Default implementation of {@link FeatureDispatcher}.
 * Discovers generated {@link FeatureMetadata} via {@link ServiceLoader}
 * and creates dispatch proxies cached as singletons per feature type.
 */
public class DefaultFeatureDispatcher implements FeatureDispatcher {

    /**
     * The lowest metadata version whose proxies emit dispatch events (ADR-025). FlagZen
     * 2.0.0 generates version 3, which is also hook-aware; this threshold stays at 2 on
     * purpose, separate from the cross-module admission threshold in FeatureCatalog.
     */
    private static final int HOOK_AWARE_METADATA_VERSION = 2;

    private static final System.Logger HOOKS_LOGGER = System.getLogger("com.flagzen.hooks");

    private final FlagProvider flagProvider;
    private final ConcurrentMap<Class<?>, Object> proxyCache = new ConcurrentHashMap<>();
    private final FeatureCatalog catalog;
    private final List<ContextAccessor> contextAccessors;
    private final EvaluationContext defaultContext;
    private final DispatchHookNotifier hookNotifier;

    public DefaultFeatureDispatcher(FlagProvider flagProvider) {
        this(flagProvider, (EvaluationContext) null, List.of(), List.of());
    }

    /**
     * Creates a dispatcher with registered dispatch hooks and the default
     * logging hook-failure handler.
     *
     * @param flagProvider the flag provider
     * @param hooks the dispatch hooks, notified in registration order
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, List<DispatchHook> hooks) {
        this(flagProvider, (EvaluationContext) null, List.of(), hooks);
    }

    /**
     * Creates a dispatcher with registered dispatch hooks and an explicit
     * hook-failure handler.
     *
     * @param flagProvider the flag provider
     * @param hooks the dispatch hooks, notified in registration order
     * @param hookFailureHandler the sink hook failures are routed to
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, List<DispatchHook> hooks,
                                    HookFailureHandler hookFailureHandler) {
        this(flagProvider, (EvaluationContext) null, List.of(), hooks, hookFailureHandler);
    }

    /**
     * Creates a dispatcher with explicit context accessors.
     *
     * @param flagProvider the flag provider
     * @param contextAccessors the context accessors, consulted in priority order
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, ContextAccessor... contextAccessors) {
        this(flagProvider, (EvaluationContext) null, List.of(contextAccessors), List.of());
    }

    /**
     * Creates a dispatcher with a default evaluation context and no accessors.
     *
     * @param flagProvider the flag provider
     * @param defaultContext the default evaluation context, used as last resort
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, EvaluationContext defaultContext) {
        this(flagProvider, defaultContext, List.of(), List.of());
    }

    /**
     * Creates a dispatcher with a default evaluation context and explicit context accessors.
     *
     * @param flagProvider the flag provider
     * @param defaultContext the default evaluation context, used as last resort
     * @param contextAccessors the context accessors, consulted in priority order
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, EvaluationContext defaultContext, ContextAccessor... contextAccessors) {
        this(flagProvider, defaultContext, List.of(contextAccessors), List.of());
    }

    /**
     * Canonical constructor minus the failure handler: the single place the
     * default {@link LoggingHookFailureHandler} is chosen for legacy constructors.
     */
    private DefaultFeatureDispatcher(FlagProvider flagProvider, EvaluationContext defaultContext,
                                     List<ContextAccessor> contextAccessors, List<DispatchHook> hooks) {
        this(flagProvider, defaultContext, contextAccessors, hooks, LoggingHookFailureHandler.INSTANCE);
    }

    private DefaultFeatureDispatcher(FlagProvider flagProvider, EvaluationContext defaultContext,
                                     List<ContextAccessor> contextAccessors, List<DispatchHook> hooks,
                                     HookFailureHandler hookFailureHandler) {
        this.flagProvider = flagProvider;
        this.defaultContext = defaultContext;
        this.hookNotifier = DispatchHookNotifier.of(hooks, hookFailureHandler);
        this.contextAccessors = contextAccessors.stream()
                .sorted(Comparator.comparingInt(ContextAccessor::priority))
                .toList();
        this.catalog = FeatureCatalog.load();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T resolve(Class<T> featureType) {
        resolveContextFromAccessors();
        return (T) proxyCache.computeIfAbsent(featureType, this::createProxy);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T resolve(Class<T> featureType, EvaluationContext context) {
        if (context != null) {
            FlagContext.set(context);
        } else {
            FlagContext.clear();
        }
        return (T) proxyCache.computeIfAbsent(featureType, this::createProxy);
    }

    /**
     * Resolves context from the chain: accessor > scoped (FlagContext.current()) > default.
     * If any accessor provides a context, sets it in {@link FlagContext}.
     * If no accessor provides context and no scoped context is active,
     * falls back to the default context if configured.
     */
    private void resolveContextFromAccessors() {
        for (ContextAccessor accessor : contextAccessors) {
            var context = accessor.getContext();
            if (context.isPresent()) {
                FlagContext.set(context.get());
                return;
            }
        }
        if (FlagContext.current() == null && defaultContext != null) {
            FlagContext.set(defaultContext);
        }
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object createProxy(Class<?> featureType) {
        FeatureMetadata metadata = catalog.metadataFor(featureType);
        if (metadata == null) {
            throw new FlagZenException(
                    "No FeatureMetadata found for " + featureType.getName()
                            + ". Ensure the @Feature annotation is processed and the metadata is registered.");
        }
        warnWhenHooksCannotObserve(metadata);
        // The merged map and the merged DEFAULT -- each feature's own plus every module's
        // contributions -- go into the unchanged 4-arg createProxy, so the dispatch path
        // itself is untouched and hook emission keeps its single construction route. Both
        // were resolved once while the catalog was built, never per dispatch.
        return metadata.createProxy(flagProvider, catalog.variantSuppliersFor(featureType),
                catalog.defaultVariantSupplierFor(featureType), hookNotifier);
    }

    /**
     * ADR-025 staleness diagnostic: when hooks are registered but the feature's metadata
     * predates the hook-aware SPI (version &lt; 2), its proxy silently ignores the notifier.
     * Warns once per stale feature -- this method runs inside the {@code proxyCache}
     * miss path, which executes at most once per feature type, never per dispatch.
     */
    private void warnWhenHooksCannotObserve(FeatureMetadata<?> metadata) {
        if (!hookNotifier.hasHooks() || metadata.metadataVersion() >= HOOK_AWARE_METADATA_VERSION) {
            return;
        }
        HOOKS_LOGGER.log(System.Logger.Level.WARNING,
                () -> "feature " + metadata.featureType().getName()
                        + " was generated by an older FlagZen; recompile to receive dispatch events");
    }
}
