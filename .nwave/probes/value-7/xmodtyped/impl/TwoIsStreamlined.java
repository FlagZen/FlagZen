package probe.impl;

import com.flagzen.Variant;
import probe.api.TypedCheckout;

@Variant(intValue = 2, of = TypedCheckout.class)
class TwoIsStreamlined implements TypedCheckout {
    @Override public String label() { return "streamlined"; }
}
