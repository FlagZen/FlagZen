package com.example.dup;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.lang.Class;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.function.Supplier;

public class LocalFeature_FlagZenMetadata implements FeatureMetadata<LocalFeature> {
  @Override
  public Class<LocalFeature> featureType() {
    return LocalFeature.class;
  }

  @Override
  public String flagKey() {
    return "dup-default";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.REQUIRED;
  }

  @Override
  public Map<String, Supplier<LocalFeature>> variantSuppliers() {
    return Map.of();
  }

  @Override
  public Supplier<LocalFeature> defaultVariantSupplier() {
    return (Supplier<LocalFeature>) AlphaDefault::new;
  }

  @Override
  public LocalFeature createProxy(FlagProvider flagProvider,
      Map<String, Supplier<LocalFeature>> variants, Supplier<LocalFeature> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public LocalFeature createProxy(FlagProvider flagProvider,
      Map<String, Supplier<LocalFeature>> variants, Supplier<LocalFeature> defaultVariant,
      DispatchHookNotifier notifier) {
    return new LocalFeature_FlagZenProxy(flagProvider, variants, defaultVariant, FallbackStrategy.REQUIRED, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
