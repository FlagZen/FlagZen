package com.example.probe;

import java.util.function.Supplier;

/** Stand-in for the designed com.flagzen.spi.VariantContribution. */
public interface ContributionProbe {
    Class<?> featureType();
    String variantKey();
    String contributingClassName();
    Supplier<?> supplier();
}
