package com.flagzen.examples.howto.hooks;

import com.flagzen.Variant;

@Variant(value = "EMAIL", of = Notifier.class)
public class EmailNotifier implements Notifier {
    @Override
    public String send(String message) { return "email:" + message; }
}
