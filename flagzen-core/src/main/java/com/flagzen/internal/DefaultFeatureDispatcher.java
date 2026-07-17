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
import java.util.Map;
import java.util.ServiceLoader;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

/**
 * Default implementation of {@link FeatureDispatcher}.
 * Discovers generated {@link FeatureMetadata} via {@link ServiceLoader}
 * and creates dispatch proxies cached as singletons per feature type.
 */
public class DefaultFeatureDispatcher implements FeatureDispatcher {

    private final FlagProvider flagProvider;
    private final ConcurrentMap<Class<?>, Object> proxyCache = new ConcurrentHashMap<>();
    private final Map<Class<?>, FeatureMetadata<?>> metadataByType;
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
        this.metadataByType = discoverMetadata();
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
        FeatureMetadata metadata = metadataByType.get(featureType);
        if (metadata == null) {
            throw new FlagZenException(
                    "No FeatureMetadata found for " + featureType.getName()
                            + ". Ensure the @Feature annotation is processed and the metadata is registered.");
        }
        return metadata.createProxy(flagProvider, metadata.variantSuppliers(), metadata.defaultVariantSupplier(), hookNotifier);
    }

    private static Map<Class<?>, FeatureMetadata<?>> discoverMetadata() {
        ConcurrentMap<Class<?>, FeatureMetadata<?>> map = new ConcurrentHashMap<>();
        @SuppressWarnings("rawtypes")
        ServiceLoader<FeatureMetadata> loader = ServiceLoader.load(FeatureMetadata.class);
        for (FeatureMetadata<?> metadata : loader) {
            map.put(metadata.featureType(), metadata);
        }
        return map;
    }
}
