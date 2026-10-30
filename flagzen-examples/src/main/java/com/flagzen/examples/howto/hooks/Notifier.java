package com.flagzen.examples.howto.hooks;

import com.flagzen.Feature;

@Feature("howto-hooks-notifier")
public interface Notifier {
    String send(String message);
}
