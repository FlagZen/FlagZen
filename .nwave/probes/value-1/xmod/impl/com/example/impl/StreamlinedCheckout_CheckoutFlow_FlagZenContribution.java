package com.example.impl;

import com.example.api.CheckoutFlow;
import com.example.probe.ContributionProbe;

import java.util.function.Supplier;

/** Hand-written stand-in for the generated contribution, in the VARIANT's own package. */
public final class StreamlinedCheckout_CheckoutFlow_FlagZenContribution implements ContributionProbe {
    @Override public Class<?> featureType() { return CheckoutFlow.class; }
    @Override public String variantKey() { return "STREAMLINED"; }
    @Override public String contributingClassName() { return "com.example.impl.StreamlinedCheckout"; }
    @Override public Supplier<?> supplier() { return (Supplier<CheckoutFlow>) StreamlinedCheckout::new; }
}
