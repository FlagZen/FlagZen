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
import java.util.Optional;
import java.util.function.Supplier;

public class OrderedCheckout_FlagZenProxy implements OrderedCheckout {
  private final FlagProvider flagProvider;

  private final Supplier<OrderedCheckout> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  private final Supplier<OrderedCheckout> variant0;

  OrderedCheckout_FlagZenProxy(FlagProvider flagProvider, Supplier<OrderedCheckout> defaultVariant,
      FallbackStrategy fallbackStrategy, DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
    this.variant0 = (Supplier<OrderedCheckout>) ClassicOrderedCheckout::new;
  }

  private OrderedCheckout resolveVariant() {
    EvaluationContext context = FlagContext.current();
    Optional<String> flagValue = (context != null) ? flagProvider.getString("ordered-checkout", context) : flagProvider.getString("ordered-checkout");
    String rawValue = flagValue.orElse(null);
    if (rawValue != null) {
      if (rawValue.equals("CLASSIC")) {
        notifier.dispatched("ordered-checkout", DispatchOutcome.RESOLVED, rawValue, rawValue);
        return variant0.get();
      }
    }
    if (defaultVariant != null) {
      notifier.dispatched("ordered-checkout", DispatchOutcome.DEFAULT_VARIANT, null, rawValue);
      return defaultVariant.get();
    }
    if (rawValue == null) {
      notifier.dispatched("ordered-checkout", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("ordered-checkout");
    }
    notifier.dispatched("ordered-checkout", DispatchOutcome.UNMATCHED_VALUE, null, rawValue);
    throw UnmatchedVariantException.forConditionFeature("ordered-checkout", rawValue, "");
  }

  @Override
  public String name() {
    return resolveVariant().name();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[ordered-checkout]";
  }
}
