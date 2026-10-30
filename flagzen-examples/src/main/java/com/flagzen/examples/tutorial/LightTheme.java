package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(booleanValue = false, of = DarkMode.class)
public class LightTheme implements DarkMode {
    @Override
    public String theme() {
        return "light";
    }
}
