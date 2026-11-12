package com.flagzen.internal;

import com.flagzen.EvaluationContext;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZenException;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import com.flagzen.spi.HookFailureHandler;

import com.flagzen.spi.ContextAccessor;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Supplier;

/**
 * Default implementation of {@link FeatureDispatcher}.
 * Discovers generated {@link FeatureMetadata} via {@link ServiceLoader}
 * and creates dispatch proxies cached as singletons per feature type.
 *
 * <p>Context (ADR-011, amended 2026-10-30): {@code resolve} never writes
 * {@link com.flagzen.FlagContext}. {@link #resolve(Class, EvaluationContext)} returns an
 * uncached proxy bound to its context. Cached proxies apply accessor &gt; scoped &gt;
 * default at dispatch time, on the dispatching thread.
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
    /** The catalog merge per feature type, shared by the cached proxy and every bound proxy. */
    private final ConcurrentMap<Class<?>, MergedVariants> mergedVariants = new ConcurrentHashMap<>();
    private final FeatureCatalog catalog;
    /** The provider cached proxies use: {@link #flagProvider}, or it wrapped to apply ADR-011. */
    private final FlagProvider dispatchProvider;
    private final Set<Class<?>> staleFeaturesWarned = ConcurrentHashMap.newKeySet();
    private final DispatchHookNotifier hookNotifier;

    /**
     * Creates a dispatcher with no hooks, no context accessors and no default context.
     * Cached proxies hand the scoped context ({@link com.flagzen.FlagContext#run}) to the
     * provider when one is active, and make a contextless lookup otherwise.
     *
     * @param flagProvider the flag provider
     */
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
     * @throws NullPointerException if the array or one of its elements is null
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, ContextAccessor... contextAccessors) {
        this(flagProvider, (EvaluationContext) null, accessorList(contextAccessors), List.of());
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
     * @throws NullPointerException if the array or one of its elements is null
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, EvaluationContext defaultContext, ContextAccessor... contextAccessors) {
        this(flagProvider, defaultContext, accessorList(contextAccessors), List.of());
    }

    /** Copies the varargs accessors, refusing a null array or element with a message naming it. */
    private static List<ContextAccessor> accessorList(ContextAccessor[] contextAccessors) {
        Objects.requireNonNull(contextAccessors, "contextAccessors must not be null");
        for (ContextAccessor accessor : contextAccessors) {
            Objects.requireNonNull(accessor, "contextAccessors must not contain null");
        }
        return List.of(contextAccessors);
    }

    /**
     * The legacy constructors' common route: it chooses the default
     * {@link LoggingHookFailureHandler} and loads the catalog from the classpath.
     */
    private DefaultFeatureDispatcher(FlagProvider flagProvider, EvaluationContext defaultContext,
                                     List<ContextAccessor> contextAccessors, List<DispatchHook> hooks) {
        this(flagProvider, defaultContext, contextAccessors, hooks, LoggingHookFailureHandler.INSTANCE);
    }

    /**
     * Creates a fully configured dispatcher that builds its {@link FeatureCatalog} from the
     * classpath with {@link FeatureCatalog#load()}.
     *
     * @param flagProvider the flag provider
     * @param defaultContext the default evaluation context, used as last resort; may be null
     * @param contextAccessors the context accessors, consulted by ascending priority
     * @param hooks the dispatch hooks, notified in registration order
     * @param hookFailureHandler the sink hook failures are routed to
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, EvaluationContext defaultContext,
                                    List<ContextAccessor> contextAccessors, List<DispatchHook> hooks,
                                    HookFailureHandler hookFailureHandler) {
        this(flagProvider, defaultContext, contextAccessors, hooks, hookFailureHandler, FeatureCatalog.load());
    }

    /**
     * Creates a dispatcher with no hooks, accessors or default context that reads features
     * from a prebuilt catalog instead of loading one.
     *
     * <p>Loading a catalog runs the service loads, the admission checks and the startup
     * completeness report. A caller that builds several dispatchers for one classpath (one
     * per test, or alongside a framework's own discovery) builds the catalog once and
     * shares it, so that work and its warnings happen once.
     *
     * @param flagProvider the flag provider
     * @param catalog the feature catalog to read; must not be null
     * @throws NullPointerException if the catalog is null
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, FeatureCatalog catalog) {
        this(flagProvider, null, List.of(), List.of(), LoggingHookFailureHandler.INSTANCE, catalog);
    }

    /**
     * Canonical constructor: a fully configured dispatcher reading features from a prebuilt
     * catalog. See {@link #DefaultFeatureDispatcher(FlagProvider, FeatureCatalog)} for why a
     * caller shares one catalog.
     *
     * @param flagProvider the flag provider
     * @param defaultContext the default evaluation context, used as last resort; may be null
     * @param contextAccessors the context accessors, consulted by ascending priority
     * @param hooks the dispatch hooks, notified in registration order
     * @param hookFailureHandler the sink hook failures are routed to
     * @param catalog the feature catalog to read; must not be null
     * @throws NullPointerException if the catalog is null
     */
    public DefaultFeatureDispatcher(FlagProvider flagProvider, EvaluationContext defaultContext,
                                    List<ContextAccessor> contextAccessors, List<DispatchHook> hooks,
                                    HookFailureHandler hookFailureHandler, FeatureCatalog catalog) {
        this.catalog = Objects.requireNonNull(catalog, "catalog must not be null");
        this.flagProvider = flagProvider;
        this.hookNotifier = DispatchHookNotifier.of(hooks, hookFailureHandler);
        this.dispatchProvider = dispatchProvider(flagProvider, contextAccessors, defaultContext);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T resolve(Class<T> featureType) {
        return (T) proxyCache.computeIfAbsent(featureType, type -> createProxy(type, dispatchProvider));
    }

    /**
     * Returns a new proxy bound to {@code context}; it is deliberately not cached, since
     * contexts are per request and unbounded in number. A {@code null} context means "no
     * bound context" and returns the same proxy as {@link #resolve(Class)}. Never writes
     * {@link com.flagzen.FlagContext}.
     */
    @Override
    @SuppressWarnings("unchecked")
    public <T> T resolve(Class<T> featureType, EvaluationContext context) {
        if (context == null) {
            return resolve(featureType);
        }
        return (T) createProxy(featureType, new BoundContextFlagProvider(flagProvider, context));
    }

    /**
     * The provider handed to cached proxies. Only when accessors or a default context are
     * configured does it need to apply the ambient context chain at dispatch time (ADR-011);
     * otherwise the configured provider is used directly, keeping the hot path unchanged.
     */
    private static FlagProvider dispatchProvider(FlagProvider flagProvider, List<ContextAccessor> accessors,
                                                 EvaluationContext defaultContext) {
        if (accessors.isEmpty() && defaultContext == null) {
            return flagProvider;
        }
        return new ContextResolvingFlagProvider(flagProvider, accessors, defaultContext);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private Object createProxy(Class<?> featureType, FlagProvider provider) {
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
        // are merged once per feature type, never per bound resolve or per dispatch.
        MergedVariants merged = mergedVariants.computeIfAbsent(featureType, type -> new MergedVariants(
                catalog.variantSuppliersFor(type), catalog.defaultVariantSupplierFor(type)));
        return metadata.createProxy(provider, merged.suppliers(), merged.defaultSupplier(), hookNotifier);
    }

    /** One feature's merged variants and merged default; the default may be null. */
    private record MergedVariants(Map<String, Supplier<?>> suppliers, Supplier<?> defaultSupplier) {
    }

    /**
     * ADR-025 staleness diagnostic: when hooks are registered but the feature's metadata
     * predates the hook-aware SPI (version &lt; 2), its proxy silently ignores the notifier.
     * Warns once per stale feature: proxy construction runs once per feature type for
     * {@link #resolve(Class)} but on every {@link #resolve(Class, EvaluationContext)}, so
     * the warned set keeps it to one line per type. Never runs per dispatch.
     */
    private void warnWhenHooksCannotObserve(FeatureMetadata<?> metadata) {
        if (!hookNotifier.hasHooks() || metadata.metadataVersion() >= HOOK_AWARE_METADATA_VERSION
                || !staleFeaturesWarned.add(metadata.featureType())) {
            return;
        }
        HOOKS_LOGGER.log(System.Logger.Level.WARNING,
                () -> "feature " + metadata.featureType().getName()
                        + " was generated by an older FlagZen; recompile to receive dispatch events");
    }
}
