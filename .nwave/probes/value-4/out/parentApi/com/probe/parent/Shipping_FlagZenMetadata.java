package com.probe.parent;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.function.Supplier;

public class Shipping_FlagZenMetadata implements FeatureMetadata<Shipping> {
  @Override
  public Class<Shipping> featureType() {
    return Shipping.class;
  }

  @Override
  public String flagKey() {
    return "shipping";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.EXCEPTION;
  }

  @Override
  public Map<String, Supplier<Shipping>> variantSuppliers() {
    return Map.of();
  }

  @Override
  public Supplier<Shipping> defaultVariantSupplier() {
    return null;
  }

  @Override
  public Shipping createProxy(FlagProvider flagProvider, Map<String, Supplier<Shipping>> variants,
      Supplier<Shipping> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public Shipping createProxy(FlagProvider flagProvider, Map<String, Supplier<Shipping>> variants,
      Supplier<Shipping> defaultVariant, DispatchHookNotifier notifier) {
    return new Shipping_FlagZenProxy(flagProvider, variants, defaultVariant, FallbackStrategy.EXCEPTION, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
