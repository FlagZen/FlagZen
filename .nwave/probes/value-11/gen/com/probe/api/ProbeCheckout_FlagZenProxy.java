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

public class ProbeCheckout_FlagZenProxy implements ProbeCheckout {
  private final FlagProvider flagProvider;

  private final Map<String, Supplier<ProbeCheckout>> variants;

  private final Supplier<ProbeCheckout> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  ProbeCheckout_FlagZenProxy(FlagProvider flagProvider,
      Map<String, Supplier<ProbeCheckout>> variants, Supplier<ProbeCheckout> defaultVariant,
      FallbackStrategy fallbackStrategy, DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.variants = variants;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
  }

  private ProbeCheckout resolveVariant() {
    EvaluationContext context = FlagContext.current();
    Optional<String> flagValue = (context != null) ? flagProvider.getString("probe-checkout", context) : flagProvider.getString("probe-checkout");
    String rawValue = flagValue.orElse(null);
    if (rawValue != null) {
      Supplier<ProbeCheckout> supplier = variants.get(rawValue);
      if (supplier != null) {
        notifier.dispatched("probe-checkout", DispatchOutcome.RESOLVED, rawValue, rawValue);
        return supplier.get();
      }
    }
    if (defaultVariant != null) {
      notifier.dispatched("probe-checkout", DispatchOutcome.DEFAULT_VARIANT, null, rawValue);
      return defaultVariant.get();
    }
    if (rawValue == null) {
      notifier.dispatched("probe-checkout", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("probe-checkout");
    }
    notifier.dispatched("probe-checkout", DispatchOutcome.UNMATCHED_VALUE, null, rawValue);
    throw new UnmatchedVariantException("probe-checkout", rawValue, variants.keySet());
  }

  @Override
  public String execute() {
    return resolveVariant().execute();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[probe-checkout]";
  }
}
