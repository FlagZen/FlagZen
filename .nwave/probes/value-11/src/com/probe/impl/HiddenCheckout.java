package com.probe.impl;

import com.flagzen.Variant;
import com.probe.api.ProbeCheckout;

@Variant(value = "HIDDEN", of = ProbeCheckout.class)
class HiddenCheckout implements ProbeCheckout {
    @Override
    public String execute() {
        return "HiddenCheckout";
    }
}
