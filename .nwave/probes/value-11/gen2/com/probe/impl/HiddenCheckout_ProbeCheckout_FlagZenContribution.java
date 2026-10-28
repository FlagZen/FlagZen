package com.probe.impl;

import com.flagzen.spi.VariantContribution;
import com.probe.api.ProbeCheckout;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.function.Supplier;

/**
 * Generated announcement that HiddenCheckout contributes variants of ProbeCheckout.
 */
public class HiddenCheckout_ProbeCheckout_FlagZenContribution implements VariantContribution<ProbeCheckout> {
  /**
   * Required by java.util.ServiceLoader.
   */
  public HiddenCheckout_ProbeCheckout_FlagZenContribution() {
  }

  @Override
  public Class<ProbeCheckout> featureType() {
    return ProbeCheckout.class;
  }

  @Override
  public String contributingClassName() {
    return "com.probe.impl.HiddenCheckout";
  }

  @Override
  public Map<String, Supplier<ProbeCheckout>> variantSuppliers() {
    return Map.of(
            "HIDDEN", (Supplier<ProbeCheckout>) HiddenCheckout::new);
  }
}
