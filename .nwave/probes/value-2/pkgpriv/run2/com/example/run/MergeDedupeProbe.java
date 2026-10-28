package com.example.run;

import com.example.probe.ContributionProbe;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.FeatureMetadata;

import java.util.HashMap;
import java.util.Map;
import java.util.ServiceLoader;
import java.util.TreeMap;
import java.util.function.Supplier;

/**
 * Simulates FeatureCatalog for the SAME-PACKAGE package-private case after value 1:
 * the feature's own metadata map AND a contribution both carry each variant value,
 * with the SAME contributing class name, so the union must dedupe by name equality.
 */
public final class MergeDedupeProbe {

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void main(String[] args) throws Exception {
        Map<Class<?>, FeatureMetadata<?>> metadataByType = new HashMap<>();
        for (FeatureMetadata<?> m : ServiceLoader.load(FeatureMetadata.class)) {
            metadataByType.put(m.featureType(), m);
        }
        Class<?> feature = Class.forName("com.example.pp.Checkout");
        FeatureMetadata metadata = metadataByType.get(feature);

        // Stand-in for metadata.variantClassNames(): what the generator would emit.
        Map<String, String> ownClassNames = Map.of(
                "CLASSIC", "com.example.pp.ClassicCheckout",
                "STREAMLINED", "com.example.pp.StreamlinedCheckout");

        Map<String, Supplier<?>> merged = new TreeMap<>(metadata.variantSuppliers());
        Map<String, String> nameByKey = new TreeMap<>(ownClassNames);
        int conflicts = 0;
        for (ContributionProbe c : ServiceLoader.load(ContributionProbe.class)) {
            if (!c.featureType().equals(feature)) {
                continue;
            }
            String existing = nameByKey.get(c.variantKey());
            if (existing == null) {
                merged.put(c.variantKey(), c.supplier());
                nameByKey.put(c.variantKey(), c.contributingClassName());
            } else if (existing.equals(c.contributingClassName())) {
                System.out.println("dedupe (name equality): " + c.variantKey() + " -> " + existing);
            } else {
                conflicts++;
                System.out.println("CONFLICT: " + c.variantKey());
            }
        }
        System.out.println("own keys: " + metadata.variantSuppliers().keySet());
        System.out.println("merged keys: " + merged.keySet());
        System.out.println("conflicts: " + conflicts);

        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout", "CLASSIC");
        Object proxy = metadata.createProxy(provider, (Map) merged, null);
        Object result = proxy.getClass().getMethod("run").invoke(proxy);
        System.out.println("DISPATCH RESULT: " + result);
        if (!"classic".equals(result) || conflicts != 0) {
            throw new AssertionError("expected classic with no conflict, got " + result + "/" + conflicts);
        }
        System.out.println("PROBE PASS");
    }
}
