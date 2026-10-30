package com.flagzen.examples.howto.typed.ordered;

import com.flagzen.CloseTo;
import com.flagzen.Variant;

@Variant(doubleValue = @CloseTo(value = 0.15, delta = 0.01), of = Discount.class, order = 1)
public class PremiumDiscount implements Discount {
    @Override
    public double rate() { return 0.15; }
}
