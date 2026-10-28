package com.example.impl;

import com.example.api.Fallbackable;
import com.flagzen.DefaultVariant;

@DefaultVariant(of = Fallbackable.class)
public class ContributedDefault implements Fallbackable {
    @Override public String execute() { return "ContributedDefault"; }
}
