package com.flagzen.spi;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.internal.InMemoryFlagProvider;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifies the SPI-evolution defaults: metadata compiled against FlagZen &lt;= 1.1.x
 * (no overrides) reports version 1 and dispatches through the 3-argument
 * {@code createProxy}, ignoring the notifier -- binary compatibility by construction.
 */
class FeatureMetadataDefaultsTest {

    private static final Object LEGACY_PROXY = new Object();

    private static final FeatureMetadata<Object> LEGACY_METADATA = new FeatureMetadata<>() {
        @Override
        public Class<Object> featureType() {
            return Object.class;
        }

        @Override
        public String flagKey() {
            return "legacy-flag";
        }

        @Override
        public FallbackStrategy fallbackStrategy() {
            return FallbackStrategy.EXCEPTION;
        }

        @Override
        public Map<String, Supplier<Object>> variantSuppliers() {
            return Map.of();
        }

        @Override
        public Supplier<Object> defaultVariantSupplier() {
            return null;
        }

        @Override
        public Object createProxy(FlagProvider flagProvider, Map<String, Supplier<Object>> variants,
                                  Supplier<Object> defaultVariant) {
            return LEGACY_PROXY;
        }
    };

    @Test
    void legacyMetadataReportsVersionOne() {
        assertThat(LEGACY_METADATA.metadataVersion()).isEqualTo(1);
    }

    @Test
    void notifierAwareCreateProxyDelegatesToTheLegacyThreeArgumentForm() {
        Object proxy = LEGACY_METADATA.createProxy(
                new InMemoryFlagProvider(), Map.of(), null,
                DispatchHookNotifier.of(List.of(event -> { })));

        assertThat(proxy).isSameAs(LEGACY_PROXY);
    }
}
