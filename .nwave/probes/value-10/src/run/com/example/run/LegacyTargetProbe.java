package com.example.run;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.function.Supplier;

public final class LegacyTargetProbe {

    public static void main(String[] args) throws Exception {
        URL[] urls = new URL[args.length - 1];
        for (int i = 1; i < args.length; i++) {
            urls[i - 1] = Path.of(args[i]).toUri().toURL();
        }
        ClassLoader isolated = new URLClassLoader("isolated", urls, LegacyTargetProbe.class.getClassLoader());
        Thread.currentThread().setContextClassLoader(isolated);

        String flagValue = args[0];
        FlagProvider provider = key -> Optional.of(flagValue);

        // 1. what ServiceLoader sees under the swapped TCCL
        for (FeatureMetadata<?> md : ServiceLoader.load(FeatureMetadata.class, isolated)) {
            System.out.println("SEEN metadata=" + md.getClass().getName()
                    + " feature=" + md.featureType().getName()
                    + " metadataVersion=" + md.metadataVersion()
                    + " ownVariants=" + md.variantSuppliers().keySet());
        }

        // 2. today's public facade, no contribution SPI in existence
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        Class<?> feature = isolated.loadClass("com.example.legacy.LegacyCheckout");
        try {
            Object proxy = dispatcher.resolve(feature);
            Object result = feature.getMethod("checkout").invoke(proxy);
            System.out.println("TODAY flag=" + flagValue + " dispatch=" + result);
        } catch (Exception e) {
            Throwable c = e.getCause() == null ? e : e.getCause();
            System.out.println("TODAY flag=" + flagValue + " threw=" + c.getClass().getName() + ": " + c.getMessage());
        }

        // 3. simulate value 1's merge: hand the legacy metadata a map that also holds the
        //    cross-module contribution, to measure what an unchecked merge would observe.
        @SuppressWarnings({"unchecked", "rawtypes"})
        FeatureMetadata legacy = ServiceLoader.load(FeatureMetadata.class, isolated).iterator().next();
        Class<?> contributed = isolated.loadClass("com.example.x.StreamlinedLegacyCheckout");
        Supplier<Object> contributedSupplier = () -> {
            try {
                return contributed.getDeclaredConstructor().newInstance();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
        @SuppressWarnings({"unchecked", "rawtypes"})
        Map merged = Map.of(
                "CLASSIC", legacy.variantSuppliers().get("CLASSIC"),
                "STREAMLINED", contributedSupplier);
        @SuppressWarnings("unchecked")
        Object mergedProxy = legacy.createProxy(provider, merged, null);
        Object mergedResult = feature.getMethod("checkout").invoke(mergedProxy);
        System.out.println("MERGED-NO-CHECK flag=" + flagValue + " dispatch=" + mergedResult);
        System.out.println("TARGET metadataVersion=" + legacy.metadataVersion());
        List<File> ignored = List.of();
    }
}
