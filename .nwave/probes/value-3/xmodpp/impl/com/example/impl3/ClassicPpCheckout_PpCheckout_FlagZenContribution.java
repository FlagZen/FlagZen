package com.example.impl3;

import com.example.api3.PpCheckout;
import java.util.function.Supplier;

/** Hand-written stand-in for the designed generated contribution, in the VARIANT's own package. */
public final class ClassicPpCheckout_PpCheckout_FlagZenContribution {
    public Class<?> featureType() { return PpCheckout.class; }
    public String variantKey() { return "CLASSIC"; }
    public String contributingClassName() { return "com.example.impl3.ClassicPpCheckout"; }
    public Supplier<?> supplier() { return (Supplier<PpCheckout>) ClassicPpCheckout::new; }
}
