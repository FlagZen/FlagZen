package com.flagzen.examples.howto.togglz;

import com.flagzen.WhenFalse;

@WhenFalse(of = DarkMode.class)
public class LightTheme implements DarkMode {
    @Override
    public String theme() { return "light"; }
}
