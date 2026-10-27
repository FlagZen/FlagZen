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

public class OrderedCheckout_FlagZenMetadata implements FeatureMetadata<OrderedCheckout> {
  @Override
  public Class<OrderedCheckout> featureType() {
    return OrderedCheckout.class;
  }

  @Override
  public String flagKey() {
    return "ordered-checkout";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.EXCEPTION;
  }

  @Override
  public Map<String, Supplier<OrderedCheckout>> variantSuppliers() {
    return Map.of(
            "CLASSIC", (Supplier<OrderedCheckout>) ClassicOrderedCheckout::new);
  }

  @Override
  public Supplier<OrderedCheckout> defaultVariantSupplier() {
    return null;
  }

  @Override
  public OrderedCheckout createProxy(FlagProvider flagProvider,
      Map<String, Supplier<OrderedCheckout>> variants, Supplier<OrderedCheckout> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public OrderedCheckout createProxy(FlagProvider flagProvider,
      Map<String, Supplier<OrderedCheckout>> variants, Supplier<OrderedCheckout> defaultVariant,
      DispatchHookNotifier notifier) {
    return new OrderedCheckout_FlagZenProxy(flagProvider, defaultVariant, FallbackStrategy.EXCEPTION, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
