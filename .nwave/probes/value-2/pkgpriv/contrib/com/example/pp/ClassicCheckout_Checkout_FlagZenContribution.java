package com.example.pp;

import com.example.probe.ContributionProbe;

import java.util.function.Supplier;

/** Stand-in for the generated contribution, in the PACKAGE-PRIVATE variant's own package
 *  (which here is also the FEATURE's package). Public class, package-private variant. */
public final class ClassicCheckout_Checkout_FlagZenContribution implements ContributionProbe {
    @Override public Class<?> featureType() { return Checkout.class; }
    @Override public String variantKey() { return "CLASSIC"; }
    @Override public String contributingClassName() { return "com.example.pp.ClassicCheckout"; }
    @Override public Supplier<?> supplier() { return (Supplier<Checkout>) ClassicCheckout::new; }
}
