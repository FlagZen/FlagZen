package com.flagzen.examples.tutorial;

import com.flagzen.Variant;

@Variant(booleanValue = true, of = DarkMode.class)
public class DarkTheme implements DarkMode {
    @Override
    public String theme() {
        return "dark";
    }
}
