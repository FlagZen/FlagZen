package com.flagzen.hooks.bounded;

import com.flagzen.Feature;
import com.flagzen.FeatureType;

/** Test fixture: an INT feature whose provider answers a per-user number. */
@Feature(value = "request-quota", type = FeatureType.INT)
public interface RequestQuota {
    String tier();
}
