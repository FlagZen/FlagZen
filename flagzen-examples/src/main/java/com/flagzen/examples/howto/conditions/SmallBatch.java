package com.flagzen.examples.howto.conditions;

import com.flagzen.DefaultVariant;

@DefaultVariant(of = BatchSize.class)
public class SmallBatch implements BatchSize {
    @Override
    public String mode() { return "small batch"; }
}
