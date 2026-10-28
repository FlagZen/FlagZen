package com.probe.api;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.function.Supplier;

public class ProbeCheckout_FlagZenMetadata implements FeatureMetadata<ProbeCheckout> {
  @Override
  public Class<ProbeCheckout> featureType() {
    return ProbeCheckout.class;
  }

  @Override
  public String flagKey() {
    return "probe-checkout";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.EXCEPTION;
  }

  @Override
  public Map<String, Supplier<ProbeCheckout>> variantSuppliers() {
    return Map.of();
  }

  @Override
  public Map<String, String> variantClassNames() {
    return Map.of();
  }

  @Override
  public Supplier<ProbeCheckout> defaultVariantSupplier() {
    return null;
  }

  @Override
  public ProbeCheckout createProxy(FlagProvider flagProvider,
      Map<String, Supplier<ProbeCheckout>> variants, Supplier<ProbeCheckout> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public ProbeCheckout createProxy(FlagProvider flagProvider,
      Map<String, Supplier<ProbeCheckout>> variants, Supplier<ProbeCheckout> defaultVariant,
      DispatchHookNotifier notifier) {
    return new ProbeCheckout_FlagZenProxy(flagProvider, variants, defaultVariant, FallbackStrategy.EXCEPTION, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
