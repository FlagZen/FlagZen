package com.flagzen.examples.howto.typed;

import com.flagzen.CloseTo;
import com.flagzen.Variant;

@Variant(doubleValue = @CloseTo(value = 0.15), of = Discount.class)
public class PremiumDiscount implements Discount {
    @Override
    public double rate() { return 0.15; }
}
