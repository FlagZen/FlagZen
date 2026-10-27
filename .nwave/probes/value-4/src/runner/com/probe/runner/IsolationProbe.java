package com.probe.runner;

import com.flagzen.internal.DefaultFeatureDispatcher;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.FeatureMetadata;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

public final class IsolationProbe {

    public static void main(String[] args) throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String dir : args) {
            urls.add(new File(dir).toURI().toURL());
        }
        ClassLoader parent = IsolationProbe.class.getClassLoader();
        try (URLClassLoader child = new URLClassLoader(
                urls.toArray(new URL[0]), parent)) {
            ClassLoader previous = Thread.currentThread().getContextClassLoader();
            Thread.currentThread().setContextClassLoader(child);
            try {
                System.out.println("TCCL = " + Thread.currentThread().getContextClassLoader());
                @SuppressWarnings("rawtypes")
                ServiceLoader<FeatureMetadata> loader = ServiceLoader.load(FeatureMetadata.class);
                int count = 0;
                for (FeatureMetadata<?> metadata : loader) {
                    count++;
                    System.out.println("metadata: " + metadata.getClass().getName()
                            + " featureType=" + metadata.featureType().getName()
                            + " loader=" + metadata.featureType().getClassLoader()
                            + " version=" + metadata.metadataVersion()
                            + " suppliers=" + metadata.variantSuppliers().keySet());
                }
                System.out.println("metadata count = " + count);

                InMemoryFlagProvider provider = new InMemoryFlagProvider();
                provider.set("checkout", "LEGACY");
                DefaultFeatureDispatcher dispatcher = new DefaultFeatureDispatcher(provider);
                System.out.println("dispatcher constructed = " + dispatcher.getClass().getName());

                Class<?> feature = child.loadClass("com.probe.api.Checkout");
                Object proxy = dispatcher.resolve(feature);
                System.out.println("resolved proxy = " + proxy);
                try {
                    Object result = feature.getMethod("describe").invoke(proxy);
                    System.out.println("describe() = " + result);
                } catch (Exception e) {
                    System.out.println("describe() threw " + unwrap(e));
                }
            } finally {
                Thread.currentThread().setContextClassLoader(previous);
            }
        } catch (Throwable t) {
            System.out.println("THROWN " + unwrap(t));
        }
    }

    private static String unwrap(Throwable t) {
        Throwable cause = t;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return cause.getClass().getName() + ": " + cause.getMessage();
    }
}
