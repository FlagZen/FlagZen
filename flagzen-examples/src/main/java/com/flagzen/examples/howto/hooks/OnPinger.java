package com.flagzen.examples.howto.hooks;

import com.flagzen.Variant;

@Variant(value = "ON", of = Pinger.class)
public class OnPinger implements Pinger {
    @Override
    public String ping() { return "pong"; }
}
