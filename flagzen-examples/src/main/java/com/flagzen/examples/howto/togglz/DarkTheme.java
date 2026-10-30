package com.flagzen.examples.howto.togglz;

import com.flagzen.WhenTrue;

@WhenTrue(of = DarkMode.class)
public class DarkTheme implements DarkMode {
    @Override
    public String theme() { return "dark"; }
}
