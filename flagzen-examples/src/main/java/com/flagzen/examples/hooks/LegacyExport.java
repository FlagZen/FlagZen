package com.flagzen.examples.hooks;

import com.flagzen.Feature;

/** Feature nobody dispatches in the example: the dead-flag report lists it. */
@Feature("legacy-export")
public interface LegacyExport {

    String export();
}
