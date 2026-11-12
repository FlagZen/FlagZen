package com.flagzen.spring;

import com.flagzen.FeatureDispatcher;
import com.flagzen.internal.DefaultFeatureDispatcher;
import com.flagzen.internal.FeatureCatalog;
import com.flagzen.internal.LoggingHookFailureHandler;
import com.flagzen.spi.DispatchHook;
import com.flagzen.spi.FlagProvider;
import com.flagzen.spi.HookFailureHandler;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;

import java.util.List;

/**
 * Spring Boot auto-configuration for FlagZen.
 * Creates a {@link FeatureDispatcher} bean from the available {@link FlagProvider}
 * and registers all discovered feature proxies as Spring beans.
 */
@AutoConfiguration
@ConditionalOnClass(FeatureDispatcher.class)
@Import(FeatureProxyRegistrar.class)
public class FlagZenAutoConfiguration {

    private static final Logger log = LoggerFactory.getLogger(FlagZenAutoConfiguration.class);

    /** Creates a new auto-configuration instance. */
    public FlagZenAutoConfiguration() { }

    /**
     * Creates a {@link FeatureDispatcher} from the available {@link FlagProvider}.
     * If no {@code FlagProvider} bean is defined, uses an {@link InMemoryFlagProvider}
     * that always returns empty, allowing default variants to activate.
     * All {@link DispatchHook} beans are registered on the dispatcher in Spring
     * {@code @Order} order; an optional {@link HookFailureHandler} bean replaces the
     * default logging failure sink. Without hook beans the dispatcher behaves exactly
     * as in v1.1.x. Backs off if the user defines their own {@code FeatureDispatcher} bean.
     *
     * @param flagProvider the flag provider, or empty if none defined
     * @param dispatchHooks the dispatch hook beans, ordered by Spring {@code @Order}
     * @param hookFailureHandler the optional hook-failure handler bean
     * @param featureCatalog the feature catalog the proxy registrar built for this context
     * @return the auto-configured feature dispatcher
     */
    @Bean
    @ConditionalOnMissingBean
    public FeatureDispatcher featureDispatcher(
            @SuppressWarnings("SpringJavaInjectionPointsAutowiringInspection")
            ObjectProvider<FlagProvider> flagProvider,
            ObjectProvider<DispatchHook> dispatchHooks,
            ObjectProvider<HookFailureHandler> hookFailureHandler,
            ObjectProvider<FeatureCatalog> featureCatalog) {
        FlagProvider provider = flagProvider.getIfAvailable(() -> {
            log.warn("No FlagProvider bean found; activating InMemoryFlagProvider fallback (dev/test only)");
            return new InMemoryFlagProvider();
        });
        List<DispatchHook> hooks = dispatchHooks.orderedStream().toList();
        HookFailureHandler failureHandler = hookFailureHandler.getIfAvailable(() -> LoggingHookFailureHandler.INSTANCE);
        // The registrar's catalog: building a second one would repeat every startup report.
        FeatureCatalog catalog = featureCatalog.getIfAvailable(FeatureCatalog::load);
        return new DefaultFeatureDispatcher(provider, null, List.of(), hooks, failureHandler, catalog);
    }
}
