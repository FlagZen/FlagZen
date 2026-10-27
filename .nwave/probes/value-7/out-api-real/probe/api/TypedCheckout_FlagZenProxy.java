package probe.api;

import com.flagzen.EvaluationContext;
import com.flagzen.FallbackStrategy;
import com.flagzen.FlagContext;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FlagProvider;
import java.lang.Integer;
import java.lang.Override;
import java.lang.String;
import java.util.Map;
import java.util.OptionalInt;
import java.util.function.Supplier;

public class TypedCheckout_FlagZenProxy implements TypedCheckout {
  private final FlagProvider flagProvider;

  private final Map<Integer, Supplier<TypedCheckout>> variants;

  private final Supplier<TypedCheckout> defaultVariant;

  private final FallbackStrategy fallbackStrategy;

  private final DispatchHookNotifier notifier;

  TypedCheckout_FlagZenProxy(FlagProvider flagProvider,
      Map<Integer, Supplier<TypedCheckout>> variants, Supplier<TypedCheckout> defaultVariant,
      FallbackStrategy fallbackStrategy, DispatchHookNotifier notifier) {
    this.flagProvider = flagProvider;
    this.variants = variants;
    this.defaultVariant = defaultVariant;
    this.fallbackStrategy = fallbackStrategy;
    this.notifier = notifier;
  }

  private TypedCheckout resolveVariant() {
    EvaluationContext context = FlagContext.current();
    OptionalInt flagValue = (context != null) ? flagProvider.getInt("typed-checkout", context) : flagProvider.getInt("typed-checkout");
    if (flagValue.isPresent()) {
      Supplier<TypedCheckout> supplier = variants.get(flagValue.getAsInt());
      if (supplier != null) {
        notifier.dispatched("typed-checkout", DispatchOutcome.RESOLVED, flagValue.getAsInt());
        return supplier.get();
      }
    }
    if (defaultVariant != null) {
      if (flagValue.isPresent()) {
        notifier.dispatched("typed-checkout", DispatchOutcome.DEFAULT_VARIANT, flagValue.getAsInt());
      } else {
        notifier.dispatched("typed-checkout", DispatchOutcome.DEFAULT_VARIANT, null, null);
      }
      return defaultVariant.get();
    }
    if (flagValue.isEmpty()) {
      notifier.dispatched("typed-checkout", DispatchOutcome.FLAG_MISSING, null, null);
      throw UnmatchedVariantException.noFlagValue("typed-checkout");
    }
    notifier.dispatched("typed-checkout", DispatchOutcome.UNMATCHED_VALUE, flagValue.getAsInt());
    throw new UnmatchedVariantException("typed-checkout", String.valueOf(flagValue.getAsInt()), variants.keySet());
  }

  @Override
  public String label() {
    return resolveVariant().label();
  }

  @Override
  public String toString() {
    return "FlagZenProxy[typed-checkout]";
  }
}
