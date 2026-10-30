package com.flagzen.examples.howto.typed;

import com.flagzen.CloseTo;
import com.flagzen.Variant;

@Variant(doubleValue = @CloseTo(value = 0.0), of = Surcharge.class)
public class NoSurcharge implements Surcharge {
    @Override
    public double rate() { return 0.0; }
}
