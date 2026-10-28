package com.example.api;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.function.Supplier;

public class CheckoutFlow_FlagZenMetadata implements FeatureMetadata<CheckoutFlow> {
  @Override
  public Class<CheckoutFlow> featureType() {
    return CheckoutFlow.class;
  }

  @Override
  public String flagKey() {
    return "checkout-flow";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.EXCEPTION;
  }

  @Override
  public Map<String, Supplier<CheckoutFlow>> variantSuppliers() {
    return Map.of();
  }

  @Override
  public Supplier<CheckoutFlow> defaultVariantSupplier() {
    return null;
  }

  @Override
  public CheckoutFlow createProxy(FlagProvider flagProvider,
      Map<String, Supplier<CheckoutFlow>> variants, Supplier<CheckoutFlow> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public CheckoutFlow createProxy(FlagProvider flagProvider,
      Map<String, Supplier<CheckoutFlow>> variants, Supplier<CheckoutFlow> defaultVariant,
      DispatchHookNotifier notifier) {
    return new CheckoutFlow_FlagZenProxy(flagProvider, variants, defaultVariant, FallbackStrategy.EXCEPTION, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
