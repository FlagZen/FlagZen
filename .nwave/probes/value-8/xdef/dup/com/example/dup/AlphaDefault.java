package com.example.dup;

import com.flagzen.DefaultVariant;

@DefaultVariant(of = LocalFeature.class)
public class AlphaDefault implements LocalFeature {
    @Override public String execute() { return "Alpha"; }
}
