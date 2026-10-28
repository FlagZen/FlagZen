package com.probe.parent;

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

public class Shipping_FlagZenProxy implements Shipping {
  private final FlagProvider flagProvider;

  private final Map<String, Supplier<Shipping>> variants;

  private final Supplier<Shipping> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  Shipping_FlagZenProxy(FlagProvider flagProvider, Map<String, Supplier<Shipping>> variants,
      Supplier<Shipping> defaultVariant, FallbackStrategy fallbackStrategy,
      DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.variants = variants;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
  }

  private Shipping resolveVariant() {
    EvaluationContext context = FlagContext.current();
    Optional<String> flagValue = (context != null) ? flagProvider.getString("shipping", context) : flagProvider.getString("shipping");
    String rawValue = flagValue.orElse(null);
    if (rawValue != null) {
      Supplier<Shipping> supplier = variants.get(rawValue);
      if (supplier != null) {
        notifier.dispatched("shipping", DispatchOutcome.RESOLVED, rawValue, rawValue);
        return supplier.get();
      }
    }
    if (defaultVariant != null) {
      notifier.dispatched("shipping", DispatchOutcome.DEFAULT_VARIANT, null, rawValue);
      return defaultVariant.get();
    }
    if (rawValue == null) {
      notifier.dispatched("shipping", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("shipping");
    }
    notifier.dispatched("shipping", DispatchOutcome.UNMATCHED_VALUE, null, rawValue);
    throw new UnmatchedVariantException("shipping", rawValue, variants.keySet());
  }

  @Override
  public String ship() {
    return resolveVariant().ship();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[shipping]";
  }
}
