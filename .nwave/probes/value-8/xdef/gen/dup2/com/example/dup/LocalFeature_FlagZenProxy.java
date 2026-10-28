package com.example.dup;

import com.flagzen.EvaluationContext;
import com.flagzen.FallbackStrategy;
import com.flagzen.FlagContext;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FlagProvider;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

public class LocalFeature_FlagZenProxy implements LocalFeature {
  private final FlagProvider flagProvider;

  private final Map<String, Supplier<LocalFeature>> variants;

  private final Supplier<LocalFeature> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  LocalFeature_FlagZenProxy(FlagProvider flagProvider, Map<String, Supplier<LocalFeature>> variants,
      Supplier<LocalFeature> defaultVariant, FallbackStrategy fallbackStrategy,
      DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.variants = variants;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
  }

  private LocalFeature resolveVariant() {
    EvaluationContext context = FlagContext.current();
    Optional<String> flagValue = (context != null) ? flagProvider.getString("dup-default", context) : flagProvider.getString("dup-default");
    String rawValue = flagValue.orElse(null);
    if (rawValue != null) {
      Supplier<LocalFeature> supplier = variants.get(rawValue);
      if (supplier != null) {
        notifier.dispatched("dup-default", DispatchOutcome.RESOLVED, rawValue, rawValue);
        return supplier.get();
      }
    }
    if (defaultVariant != null) {
      notifier.dispatched("dup-default", DispatchOutcome.DEFAULT_VARIANT, null, rawValue);
      return defaultVariant.get();
    }
    if (rawValue == null) {
      notifier.dispatched("dup-default", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("dup-default");
    }
    notifier.dispatched("dup-default", DispatchOutcome.UNMATCHED_VALUE, null, rawValue);
    throw new UnmatchedVariantException("dup-default", rawValue, variants.keySet());
  }

  @Override
  public String execute() {
    return resolveVariant().execute();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[dup-default]";
  }
}
