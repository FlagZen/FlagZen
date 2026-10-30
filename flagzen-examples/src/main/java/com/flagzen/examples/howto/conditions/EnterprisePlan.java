package com.flagzen.examples.howto.conditions;

import com.flagzen.Condition;
import com.flagzen.Variant;

@Variant(when = @Condition(matches = EnterprisePrefix.class), of = PlanFeature.class, order = 2)
public class EnterprisePlan implements PlanFeature {
    @Override
    public String dashboard() { return "enterprise dashboard"; }
}
