package com.flagzen.examples.hooks;

import com.flagzen.spi.DispatchEvent;
import com.flagzen.spi.DispatchHook;

import java.util.function.Consumer;

/**
 * A hook that writes one line per dispatch to any sink: a logger, a metrics client,
 * or (in the tests) a list.
 */
public final class DispatchLogHook implements DispatchHook {

    private final Consumer<String> sink;

    public DispatchLogHook(Consumer<String> sink) {
        this.sink = sink;
    }

    @Override
    public void onDispatch(DispatchEvent event) {
        sink.accept("flagzen dispatch feature=" + event.featureKey()
                + " outcome=" + event.outcome()
                + " variant=" + event.variantValue());
    }
}
