package com.flagzen.examples.howto.conditions;

import com.flagzen.Condition;
import com.flagzen.Variant;

@Variant(when = @Condition(matches = EnterpriseTier.class), of = PricingStrategy.class, order = 2)
public class EnterprisePricing implements PricingStrategy {
    @Override
    public String calculate() { return "enterprise"; }
}
