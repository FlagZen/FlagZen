package com.probe.api;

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

public class Checkout_FlagZenProxy implements Checkout {
  private final FlagProvider flagProvider;

  private final Map<String, Supplier<Checkout>> variants;

  private final Supplier<Checkout> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  Checkout_FlagZenProxy(FlagProvider flagProvider, Map<String, Supplier<Checkout>> variants,
      Supplier<Checkout> defaultVariant, FallbackStrategy fallbackStrategy,
      DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.variants = variants;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
  }

  private Checkout resolveVariant() {
    EvaluationContext context = FlagContext.current();
    Optional<String> flagValue = (context != null) ? flagProvider.getString("checkout", context) : flagProvider.getString("checkout");
    String rawValue = flagValue.orElse(null);
    if (rawValue != null) {
      Supplier<Checkout> supplier = variants.get(rawValue);
      if (supplier != null) {
        notifier.dispatched("checkout", DispatchOutcome.RESOLVED, rawValue, rawValue);
        return supplier.get();
      }
    }
    if (defaultVariant != null) {
      notifier.dispatched("checkout", DispatchOutcome.DEFAULT_VARIANT, null, rawValue);
      return defaultVariant.get();
    }
    if (rawValue == null) {
      notifier.dispatched("checkout", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("checkout");
    }
    notifier.dispatched("checkout", DispatchOutcome.UNMATCHED_VALUE, null, rawValue);
    throw new UnmatchedVariantException("checkout", rawValue, variants.keySet());
  }

  @Override
  public String describe() {
    return resolveVariant().describe();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[checkout]";
  }
}
