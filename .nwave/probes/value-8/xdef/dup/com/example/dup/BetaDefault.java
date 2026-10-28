package com.example.dup;

import com.flagzen.DefaultVariant;

@DefaultVariant(of = LocalFeature.class)
public class BetaDefault implements LocalFeature {
    @Override public String execute() { return "Beta"; }
}
