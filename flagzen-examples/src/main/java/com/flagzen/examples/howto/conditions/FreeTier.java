package com.flagzen.examples.howto.conditions;

import com.flagzen.Variant;

@Variant(intValue = 0, of = PricingStrategy.class, order = 1)
public class FreeTier implements PricingStrategy {
    @Override
    public String calculate() { return "free"; }
}
