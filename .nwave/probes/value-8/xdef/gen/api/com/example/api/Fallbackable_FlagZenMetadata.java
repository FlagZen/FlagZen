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

public class Fallbackable_FlagZenMetadata implements FeatureMetadata<Fallbackable> {
  @Override
  public Class<Fallbackable> featureType() {
    return Fallbackable.class;
  }

  @Override
  public String flagKey() {
    return "cross-module-fallback";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.REQUIRED;
  }

  @Override
  public Map<String, Supplier<Fallbackable>> variantSuppliers() {
    return Map.of();
  }

  @Override
  public Supplier<Fallbackable> defaultVariantSupplier() {
    return null;
  }

  @Override
  public Fallbackable createProxy(FlagProvider flagProvider,
      Map<String, Supplier<Fallbackable>> variants, Supplier<Fallbackable> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public Fallbackable createProxy(FlagProvider flagProvider,
      Map<String, Supplier<Fallbackable>> variants, Supplier<Fallbackable> defaultVariant,
      DispatchHookNotifier notifier) {
    return new Fallbackable_FlagZenProxy(flagProvider, variants, defaultVariant, FallbackStrategy.REQUIRED, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
