package com.example.api3;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.function.Supplier;

public class PpCheckout_FlagZenMetadata implements FeatureMetadata<PpCheckout> {
  @Override
  public Class<PpCheckout> featureType() {
    return PpCheckout.class;
  }

  @Override
  public String flagKey() {
    return "xmod-pp-checkout";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.EXCEPTION;
  }

  @Override
  public Map<String, Supplier<PpCheckout>> variantSuppliers() {
    return Map.of();
  }

  @Override
  public Supplier<PpCheckout> defaultVariantSupplier() {
    return null;
  }

  @Override
  public PpCheckout createProxy(FlagProvider flagProvider,
      Map<String, Supplier<PpCheckout>> variants, Supplier<PpCheckout> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public PpCheckout createProxy(FlagProvider flagProvider,
      Map<String, Supplier<PpCheckout>> variants, Supplier<PpCheckout> defaultVariant,
      DispatchHookNotifier notifier) {
    return new PpCheckout_FlagZenProxy(flagProvider, variants, defaultVariant, FallbackStrategy.EXCEPTION, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
