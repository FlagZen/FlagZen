package com.flagzen.spring.fixtures;

import com.flagzen.FallbackStrategy;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Hand-written metadata, registered as a service in the test resources, that counts its
 * own instantiations. {@link java.util.ServiceLoader} instantiates each provider once per
 * load, so the count is the number of feature catalogs built.
 */
public final class CountingMetadata implements FeatureMetadata<CountingMetadata.Counted> {

    private static final AtomicInteger INSTANCES = new AtomicInteger();

    /** Counts this instantiation. */
    public CountingMetadata() {
        INSTANCES.incrementAndGet();
    }

    /**
     * Returns how many times this metadata was instantiated in this JVM.
     *
     * @return the instantiation count
     */
    public static int instances() {
        return INSTANCES.get();
    }

    @Override
    public Class<Counted> featureType() {
        return Counted.class;
    }

    @Override
    public String flagKey() {
        return "counted";
    }

    @Override
    public FallbackStrategy fallbackStrategy() {
        return FallbackStrategy.EXCEPTION;
    }

    @Override
    public Map<String, Supplier<Counted>> variantSuppliers() {
        return Map.of();
    }

    @Override
    public Supplier<Counted> defaultVariantSupplier() {
        return null;
    }

    @Override
    public Counted createProxy(FlagProvider flagProvider, Map<String, Supplier<Counted>> variants,
                               Supplier<Counted> defaultVariant) {
        return () -> "counted";
    }

    /** The counted feature. */
    public interface Counted {
        /**
         * Returns a fixed text.
         *
         * @return a fixed text
         */
        String text();
    }
}
