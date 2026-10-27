package com.example.run;

import com.example.api.OrderedCheckout;
import com.example.api.OrderedCheckout_FlagZenMetadata;
import com.example.impl.StreamlinedOrderedCheckout;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.FeatureMetadata;

import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Supplier;

public class OrderedMergeProbe {
    public static void main(String[] args) {
        FeatureMetadata<OrderedCheckout> md = new OrderedCheckout_FlagZenMetadata();
        Map<String, Supplier<OrderedCheckout>> merged = new HashMap<>(md.variantSuppliers());
        merged.put("STREAMLINED", StreamlinedOrderedCheckout::new);
        System.out.println("MERGED MAP KEYS HANDED TO createProxy: " + new TreeSet<>(merged.keySet()));
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("ordered-checkout", args[0]);
        OrderedCheckout proxy = md.createProxy(provider, merged, null, DispatchHookNotifier.NOOP);
        System.out.println("PROXY CONSTRUCTED WITHOUT ANY DIAGNOSTIC: " + proxy);
        try {
            System.out.println("DISPATCH RESULT for flag '" + args[0] + "': " + proxy.name());
        } catch (RuntimeException e) {
            System.out.println("DISPATCH FAILED for flag '" + args[0] + "': "
                    + e.getClass().getName() + ": " + e.getMessage());
        }
        System.out.println("FeatureMetadata PUBLIC MEMBERS: "
                + Arrays.stream(FeatureMetadata.class.getMethods()).map(Method::getName).sorted().toList());
    }
}
