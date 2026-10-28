package com.example.pp;

import com.example.probe.ContributionProbe;

import java.util.function.Supplier;

public final class StreamlinedCheckout_Checkout_FlagZenContribution implements ContributionProbe {
    @Override public Class<?> featureType() { return Checkout.class; }
    @Override public String variantKey() { return "STREAMLINED"; }
    @Override public String contributingClassName() { return "com.example.pp.StreamlinedCheckout"; }
    @Override public Supplier<?> supplier() { return (Supplier<Checkout>) StreamlinedCheckout::new; }
}
