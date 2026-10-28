package com.example.api3;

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

public class PpCheckout_FlagZenProxy implements PpCheckout {
  private final FlagProvider flagProvider;

  private final Map<String, Supplier<PpCheckout>> variants;

  private final Supplier<PpCheckout> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  PpCheckout_FlagZenProxy(FlagProvider flagProvider, Map<String, Supplier<PpCheckout>> variants,
      Supplier<PpCheckout> defaultVariant, FallbackStrategy fallbackStrategy,
      DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.variants = variants;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
  }

  private PpCheckout resolveVariant() {
    EvaluationContext context = FlagContext.current();
    Optional<String> flagValue = (context != null) ? flagProvider.getString("xmod-pp-checkout", context) : flagProvider.getString("xmod-pp-checkout");
    String rawValue = flagValue.orElse(null);
    if (rawValue != null) {
      Supplier<PpCheckout> supplier = variants.get(rawValue);
      if (supplier != null) {
        notifier.dispatched("xmod-pp-checkout", DispatchOutcome.RESOLVED, rawValue, rawValue);
        return supplier.get();
      }
    }
    if (defaultVariant != null) {
      notifier.dispatched("xmod-pp-checkout", DispatchOutcome.DEFAULT_VARIANT, null, rawValue);
      return defaultVariant.get();
    }
    if (rawValue == null) {
      notifier.dispatched("xmod-pp-checkout", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("xmod-pp-checkout");
    }
    notifier.dispatched("xmod-pp-checkout", DispatchOutcome.UNMATCHED_VALUE, null, rawValue);
    throw new UnmatchedVariantException("xmod-pp-checkout", rawValue, variants.keySet());
  }

  @Override
  public String execute() {
    return resolveVariant().execute();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[xmod-pp-checkout]";
  }
}
