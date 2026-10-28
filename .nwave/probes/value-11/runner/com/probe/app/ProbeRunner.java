package com.probe.app;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.FlagProvider;
import com.probe.api.ProbeCheckout;

import java.lang.reflect.Modifier;
import java.util.Optional;

public final class ProbeRunner {
    public static void main(String[] args) throws Exception {
        FlagProvider provider = key -> Optional.of("HIDDEN");
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        ProbeCheckout proxy = dispatcher.resolve(ProbeCheckout.class);
        System.out.println("DISPATCH_RESULT=" + proxy.execute());

        Class<?> variant = Class.forName("com.probe.impl.HiddenCheckout");
        System.out.println("VARIANT_IS_PUBLIC=" + Modifier.isPublic(variant.getModifiers()));
        System.out.println("VARIANT_PACKAGE=" + variant.getPackageName());
        System.out.println("FEATURE_PACKAGE=" + ProbeCheckout.class.getPackageName());
        System.out.println("SAME_CODE_SOURCE=" + variant.getProtectionDomain().getCodeSource()
                .getLocation().equals(ProbeCheckout.class.getProtectionDomain().getCodeSource().getLocation()));
    }
}
