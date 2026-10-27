package com.probe.runner;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.internal.InMemoryFlagProvider;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;

public final class FacadeProbe {

    public static void main(String[] args) throws Exception {
        List<URL> urls = new ArrayList<>();
        for (String dir : args) {
            urls.add(new File(dir).toURI().toURL());
        }
        try (URLClassLoader child = new URLClassLoader(
                urls.toArray(new URL[0]), FacadeProbe.class.getClassLoader())) {
            ClassLoader previous = Thread.currentThread().getContextClassLoader();
            Thread.currentThread().setContextClassLoader(child);
            try {
                InMemoryFlagProvider provider = new InMemoryFlagProvider();
                provider.set("checkout", "STREAMLINED");
                FeatureDispatcher dispatcher = FlagZen.dispatcher(cfg -> cfg.provider(provider));
                System.out.println("FlagZen.dispatcher() returned " + dispatcher.getClass().getName());
                Class<?> feature = child.loadClass("com.probe.api.Checkout");
                Object proxy = dispatcher.resolve(feature);
                System.out.println("resolved " + proxy);
                try {
                    System.out.println("describe() = " + feature.getMethod("describe").invoke(proxy));
                } catch (Exception e) {
                    Throwable c = e; while (c.getCause() != null) c = c.getCause();
                    System.out.println("describe() threw " + c.getClass().getName() + ": " + c.getMessage());
                }
            } finally {
                Thread.currentThread().setContextClassLoader(previous);
            }
        } catch (Throwable t) {
            Throwable c = t; while (c.getCause() != null) c = c.getCause();
            System.out.println("THROWN " + c.getClass().getName() + ": " + c.getMessage());
        }
    }
}
