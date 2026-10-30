package com.flagzen.examples.howto.conditions;

import com.flagzen.Variant;

@Variant(value = "free", of = PlanFeature.class, order = 1)
public class FreePlan implements PlanFeature {
    @Override
    public String dashboard() { return "free dashboard"; }
}
