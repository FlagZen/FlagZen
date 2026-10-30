package com.flagzen.examples.howto.conditions;

import com.flagzen.DefaultVariant;

@DefaultVariant(of = PricingStrategy.class)
public class StandardPricing implements PricingStrategy {
    @Override
    public String calculate() { return "standard"; }
}
