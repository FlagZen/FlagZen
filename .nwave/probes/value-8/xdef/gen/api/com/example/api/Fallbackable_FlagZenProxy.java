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

public class Fallbackable_FlagZenProxy implements Fallbackable {
  private final FlagProvider flagProvider;

  private final Map<String, Supplier<Fallbackable>> variants;

  private final Supplier<Fallbackable> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  Fallbackable_FlagZenProxy(FlagProvider flagProvider, Map<String, Supplier<Fallbackable>> variants,
      Supplier<Fallbackable> defaultVariant, FallbackStrategy fallbackStrategy,
      DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.variants = variants;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
  }

  private Fallbackable resolveVariant() {
    EvaluationContext context = FlagContext.current();
    Optional<String> flagValue = (context != null) ? flagProvider.getString("cross-module-fallback", context) : flagProvider.getString("cross-module-fallback");
    String rawValue = flagValue.orElse(null);
    if (rawValue != null) {
      Supplier<Fallbackable> supplier = variants.get(rawValue);
      if (supplier != null) {
        notifier.dispatched("cross-module-fallback", DispatchOutcome.RESOLVED, rawValue, rawValue);
        return supplier.get();
      }
    }
    if (defaultVariant != null) {
      notifier.dispatched("cross-module-fallback", DispatchOutcome.DEFAULT_VARIANT, null, rawValue);
      return defaultVariant.get();
    }
    if (rawValue == null) {
      notifier.dispatched("cross-module-fallback", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("cross-module-fallback");
    }
    notifier.dispatched("cross-module-fallback", DispatchOutcome.UNMATCHED_VALUE, null, rawValue);
    throw new UnmatchedVariantException("cross-module-fallback", rawValue, variants.keySet());
  }

  @Override
  public String execute() {
    return resolveVariant().execute();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[cross-module-fallback]";
  }
}
