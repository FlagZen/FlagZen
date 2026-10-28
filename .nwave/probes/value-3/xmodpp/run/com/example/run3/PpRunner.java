package com.example.run3;

import com.example.api3.PpCheckout;
import com.flagzen.FlagZen;
import com.flagzen.internal.InMemoryFlagProvider;

import java.lang.reflect.Modifier;

/** Dispatch through the REAL public driving port: FlagZen.dispatcher(...).resolve(...). */
public final class PpRunner {
    public static void main(String[] args) {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("xmod-pp-checkout", "CLASSIC");

        PpCheckout feature = FlagZen.dispatcher(c -> c.provider(provider)).resolve(PpCheckout.class);
        String result = feature.execute();
        System.out.println("DISPATCH RESULT: " + result);

        Object variant = null;
        try {
            variant = PpCheckout.class.getClassLoader()
                    .loadClass("com.example.impl3.ClassicPpCheckout");
        } catch (ClassNotFoundException e) {
            throw new AssertionError(e);
        }
        Class<?> variantClass = (Class<?>) variant;
        System.out.println("variant class: " + variantClass.getName());
        System.out.println("variant is public: " + Modifier.isPublic(variantClass.getModifiers()));
        System.out.println("feature package: " + PpCheckout.class.getPackageName());
        System.out.println("variant package: " + variantClass.getPackageName());
        System.out.println("same classloader: " + (variantClass.getClassLoader() == PpCheckout.class.getClassLoader()));

        if (!"classic-xmod-pp".equals(result)) throw new AssertionError("wrong dispatch: " + result);
        if (Modifier.isPublic(variantClass.getModifiers())) throw new AssertionError("variant unexpectedly public");
        if (variantClass.getPackageName().equals(PpCheckout.class.getPackageName())) throw new AssertionError("same package");
        System.out.println("PROBE PASS");
    }
}
