package com.example.pp;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.function.Supplier;

public class Checkout_FlagZenMetadata implements FeatureMetadata<Checkout> {
  @Override
  public Class<Checkout> featureType() {
    return Checkout.class;
  }

  @Override
  public String flagKey() {
    return "checkout";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.EXCEPTION;
  }

  @Override
  public Map<String, Supplier<Checkout>> variantSuppliers() {
    return Map.of(
            "CLASSIC", (Supplier<Checkout>) ClassicCheckout::new,
            "STREAMLINED", (Supplier<Checkout>) StreamlinedCheckout::new);
  }

  @Override
  public Supplier<Checkout> defaultVariantSupplier() {
    return null;
  }

  @Override
  public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> variants,
      Supplier<Checkout> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public Checkout createProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> variants,
      Supplier<Checkout> defaultVariant, DispatchHookNotifier notifier) {
    return new Checkout_FlagZenProxy(flagProvider, variants, defaultVariant, FallbackStrategy.EXCEPTION, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
