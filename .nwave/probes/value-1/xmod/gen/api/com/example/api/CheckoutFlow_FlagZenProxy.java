package com.example.api;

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

public class CheckoutFlow_FlagZenProxy implements CheckoutFlow {
  private final FlagProvider flagProvider;

  private final Map<String, Supplier<CheckoutFlow>> variants;

  private final Supplier<CheckoutFlow> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  CheckoutFlow_FlagZenProxy(FlagProvider flagProvider, Map<String, Supplier<CheckoutFlow>> variants,
      Supplier<CheckoutFlow> defaultVariant, FallbackStrategy fallbackStrategy,
      DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.variants = variants;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
  }

  private CheckoutFlow resolveVariant() {
    EvaluationContext context = FlagContext.current();
    Optional<String> flagValue = (context != null) ? flagProvider.getString("checkout-flow", context) : flagProvider.getString("checkout-flow");
    String rawValue = flagValue.orElse(null);
    if (rawValue != null) {
      Supplier<CheckoutFlow> supplier = variants.get(rawValue);
      if (supplier != null) {
        notifier.dispatched("checkout-flow", DispatchOutcome.RESOLVED, rawValue, rawValue);
        return supplier.get();
      }
    }
    if (defaultVariant != null) {
      notifier.dispatched("checkout-flow", DispatchOutcome.DEFAULT_VARIANT, null, rawValue);
      return defaultVariant.get();
    }
    if (rawValue == null) {
      notifier.dispatched("checkout-flow", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("checkout-flow");
    }
    notifier.dispatched("checkout-flow", DispatchOutcome.UNMATCHED_VALUE, null, rawValue);
    throw new UnmatchedVariantException("checkout-flow", rawValue, variants.keySet());
  }

  @Override
  public String execute() {
    return resolveVariant().execute();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[checkout-flow]";
  }
}
