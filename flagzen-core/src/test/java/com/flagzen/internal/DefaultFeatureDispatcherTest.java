package com.flagzen.internal;

import com.flagzen.EvaluationContext;
import com.flagzen.FallbackStrategy;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZenException;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.acceptance.fixtures.CheckoutFlow;
import com.flagzen.acceptance.fixtures.CheckoutFlowMetadata;
import com.flagzen.acceptance.fixtures.ClassicCheckout;
import com.flagzen.acceptance.fixtures.StreamlinedCheckout;
import com.flagzen.spi.ContextAccessor;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests for DefaultFeatureDispatcher through the FeatureDispatcher driving port.
 * Test Budget: 3 behaviors x 2 = 6 max unit tests.
 *
 * Uses CheckoutFlow fixtures with hand-crafted metadata registered via ServiceLoader.
 */
class DefaultFeatureDispatcherTest {

    /**
     * Behavior 1: Proxy delegates to the variant matching the current flag value.
     * Parametrized: different flag values resolve to different variants.
     */
    @ParameterizedTest
    @CsvSource({
            "CLASSIC,ClassicCheckout",
            "STREAMLINED,StreamlinedCheckout"
    })
    void delegatesToMatchingVariant(String flagValue, String expectedResult) {
        // Given: provider with a flag value
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", flagValue);

        // And: dispatcher configured with this provider
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);

        // When: resolve and call method
        CheckoutFlow proxy = dispatcher.resolve(CheckoutFlow.class);
        String result = proxy.execute();

        // Then: delegates to matching variant
        assertThat(result).isEqualTo(expectedResult);
    }

    /**
     * Behavior 2: Proxy re-evaluates flag on every method call (dynamic dispatch).
     * Changing the flag value between calls should change which variant handles the call.
     */
    @Test
    void reEvaluatesFlagOnEveryMethodCall() {
        // Given: provider initially set to CLASSIC
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "CLASSIC");
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);

        // When: resolve proxy once, call it, change the flag value, call it again
        CheckoutFlow proxy = dispatcher.resolve(CheckoutFlow.class);
        String beforeChange = proxy.execute();
        provider.set("checkout-flow", "STREAMLINED");
        String afterChange = proxy.execute();

        // Then: the same proxy delegated to a different variant the second time
        assertThat(beforeChange).isEqualTo("ClassicCheckout");
        assertThat(afterChange).isEqualTo("StreamlinedCheckout");
    }

    /**
     * Behavior 3: Throws UnmatchedVariantException when no variant matches
     * and fallback strategy is EXCEPTION.
     */
    @Test
    void throwsWhenNoVariantMatchesWithExceptionFallback() {
        // Given: provider with unknown flag value
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "UNKNOWN");
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);

        // When: resolve and call method
        CheckoutFlow proxy = dispatcher.resolve(CheckoutFlow.class);

        // Then: throws UnmatchedVariantException
        assertThatThrownBy(proxy::execute)
                .isInstanceOf(UnmatchedVariantException.class)
                .hasMessageContaining("UNKNOWN")
                .hasMessageContaining("checkout-flow");
    }

    /**
     * Behavior 4: Dispatcher returns the same proxy instance for the same feature type
     * (singleton per feature per dispatcher).
     */
    @Test
    void returnsSameProxyInstanceForSameFeature() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "CLASSIC");
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);

        CheckoutFlow first = dispatcher.resolve(CheckoutFlow.class);
        CheckoutFlow second = dispatcher.resolve(CheckoutFlow.class);

        assertThat(first).isSameAs(second);
    }

    /**
     * Behavior 5: Dispatcher throws when no metadata found for feature type.
     */
    @Test
    void throwsWhenNoMetadataFoundForFeature() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);

        assertThatThrownBy(() -> dispatcher.resolve(Runnable.class))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining("Runnable");
    }

    /**
     * Behavior 6: The catalog merge runs once per feature type, also when every request
     * resolves a new context-bound proxy.
     */
    @Test
    void boundResolveReusesTheMergedVariantsInsteadOfMergingPerCall() {
        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(new InMemoryFlagProvider());
        dispatcher.resolve(CheckoutFlow.class);
        int readsAfterFirstProxy = CheckoutFlowMetadata.VARIANT_SUPPLIER_READS.get();

        for (int request = 0; request < 3; request++) {
            dispatcher.resolve(CheckoutFlow.class, EvaluationContext.builder().targetingKey("user-" + request).build());
        }

        assertThat(CheckoutFlowMetadata.VARIANT_SUPPLIER_READS.get()).isEqualTo(readsAfterFirstProxy);
    }

    @Test
    void nullAccessorArrayIsRejectedWithAMessageNamingIt() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();

        assertThatThrownBy(() -> new DefaultFeatureDispatcher(provider, (ContextAccessor[]) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("contextAccessors must not be null");
    }

    @Test
    void nullAccessorArrayWithDefaultContextIsRejectedWithAMessageNamingIt() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();

        assertThatThrownBy(() -> new DefaultFeatureDispatcher(provider, (EvaluationContext) null,
                (ContextAccessor[]) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("contextAccessors must not be null");
    }

    @Test
    void nullAccessorElementIsRejectedWithAMessageNamingIt() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();

        assertThatThrownBy(() -> new DefaultFeatureDispatcher(provider, (ContextAccessor) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("contextAccessors must not contain null");
    }

    @Test
    void aDispatcherBuiltFromAPrebuiltCatalogReadsThatCatalogNotTheClasspath() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "CLASSIC");
        // An empty catalog, although CheckoutFlow's metadata is registered on the classpath.
        FeatureCatalog empty = FeatureCatalog.of(java.util.List.of(), java.util.List.of());

        FeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider, empty);

        assertThatThrownBy(() -> dispatcher.resolve(CheckoutFlow.class))
                .isInstanceOf(FlagZenException.class)
                .hasMessageContaining("No FeatureMetadata found for " + CheckoutFlow.class.getName());
    }

    @Test
    void theProviderAndCatalogConstructorDispatchesThroughTheGivenCatalog() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "STREAMLINED");
        FeatureCatalog shared = FeatureCatalog.load();
        FeatureDispatcher first = new DefaultFeatureDispatcher(provider, shared);

        String result = first.resolve(CheckoutFlow.class).execute();

        assertThat(result).isEqualTo("StreamlinedCheckout");
    }

    @Test
    void theCanonicalConstructorDispatchesThroughTheGivenCatalog() {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "STREAMLINED");
        FeatureCatalog shared = FeatureCatalog.load();
        FeatureDispatcher second = new DefaultFeatureDispatcher(provider, null,
                java.util.List.of(), java.util.List.of(), LoggingHookFailureHandler.INSTANCE, shared);

        String result = second.resolve(CheckoutFlow.class).execute();

        assertThat(result).isEqualTo("StreamlinedCheckout");
    }

    @Test
    void aNullCatalogIsRejectedWithAMessageNamingIt() {
        assertThatThrownBy(() -> new DefaultFeatureDispatcher(new InMemoryFlagProvider(), (FeatureCatalog) null))
                .isInstanceOf(NullPointerException.class)
                .hasMessage("catalog must not be null");
    }
}
