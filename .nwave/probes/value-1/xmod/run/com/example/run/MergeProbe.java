package com.example.run;

import com.example.probe.ContributionProbe;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.FeatureMetadata;

import java.util.HashMap;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.function.Supplier;

/** Simulates FeatureCatalog: discover metadata, discover contributions, merge, createProxy, dispatch. */
public final class MergeProbe {

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] args) throws Exception {
        Map<Class<?>, FeatureMetadata<?>> metadataByType = new HashMap<>();
        for (FeatureMetadata<?> m : ServiceLoader.load(FeatureMetadata.class)) {
            metadataByType.put(m.featureType(), m);
        }
        System.out.println("metadata discovered: " + metadataByType.keySet());

        Map<Class<?>, Map<String, Supplier<?>>> merged = new HashMap<>();
        for (Map.Entry<Class<?>, FeatureMetadata<?>> e : metadataByType.entrySet()) {
            merged.put(e.getKey(), new HashMap<>(e.getValue().variantSuppliers()));
        }
        int contributions = 0;
        for (ContributionProbe c : ServiceLoader.load(ContributionProbe.class)) {
            contributions++;
            merged.computeIfAbsent(c.featureType(), k -> new HashMap<>())
                  .put(c.variantKey(), c.supplier());
            System.out.println("contribution: " + c.contributingClassName()
                    + " -> " + c.featureType().getName() + "#" + c.variantKey());
        }
        System.out.println("contributions discovered: " + contributions);

        Class<?> feature = Class.forName("com.example.api.CheckoutFlow");
        FeatureMetadata metadata = metadataByType.get(feature);
        System.out.println("own variantSuppliers (api module): " + metadata.variantSuppliers().keySet());
        System.out.println("merged variant keys: " + merged.get(feature).keySet());

        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout-flow", "STREAMLINED");

        Object proxy = metadata.createProxy(provider, (Map) merged.get(feature), null);
        Object result = proxy.getClass().getMethod("execute").invoke(proxy);
        System.out.println("DISPATCH RESULT: " + result);
        if (!"streamlined".equals(result)) {
            throw new AssertionError("expected streamlined, got " + result);
        }
        System.out.println("PROBE PASS");
    }
}
