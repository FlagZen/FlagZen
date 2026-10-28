package com.flagzen.acceptance.crossmodule.impl;

import com.flagzen.Variant;
import com.flagzen.acceptance.crossmodule.api.CrossModuleQuota;

/**
 * Acceptance support: the variant a LONG flag value of 50000 selects, compiled in a
 * module the feature's own module does not depend on and cannot see.
 */
@Variant(longValue = 50000L, of = CrossModuleQuota.class)
public class LargeQuota implements CrossModuleQuota {

    @Override
    public long limit() {
        return 50000L;
    }

    @Override
    public String handledBy() {
        return "LargeQuota";
    }
}
