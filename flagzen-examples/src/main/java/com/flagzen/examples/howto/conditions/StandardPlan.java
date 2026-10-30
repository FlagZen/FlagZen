package com.flagzen.examples.howto.conditions;

import com.flagzen.DefaultVariant;

@DefaultVariant(of = PlanFeature.class)
public class StandardPlan implements PlanFeature {
    @Override
    public String dashboard() { return "standard dashboard"; }
}
