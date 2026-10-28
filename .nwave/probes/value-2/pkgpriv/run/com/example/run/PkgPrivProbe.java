package com.example.run;

import com.example.pp.Checkout;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.internal.InMemoryFlagProvider;

public final class PkgPrivProbe {
    public static void main(String[] args) {
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set("checkout", args.length > 0 ? args[0] : "CLASSIC");
        FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(provider));
        Checkout checkout = dispatcher.resolve(Checkout.class);
        System.out.println("DISPATCH RESULT: " + checkout.run());
    }
}
