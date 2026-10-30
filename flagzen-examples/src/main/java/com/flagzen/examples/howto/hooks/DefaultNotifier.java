package com.flagzen.examples.howto.hooks;

import com.flagzen.DefaultVariant;

@DefaultVariant(of = Notifier.class)
public class DefaultNotifier implements Notifier {
    @Override
    public String send(String message) { return "default:" + message; }
}
