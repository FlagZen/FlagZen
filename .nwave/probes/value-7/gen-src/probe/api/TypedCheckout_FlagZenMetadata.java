package probe.api;

import com.flagzen.FallbackStrategy;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.lang.Class;
import java.lang.Integer;
import java.lang.Override;
import java.lang.String;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

public class TypedCheckout_FlagZenMetadata implements FeatureMetadata<TypedCheckout> {
  @Override
  public Class<TypedCheckout> featureType() {
    return TypedCheckout.class;
  }

  @Override
  public String flagKey() {
    return "typed-checkout";
  }

  @Override
  public FallbackStrategy fallbackStrategy() {
    return FallbackStrategy.EXCEPTION;
  }

  @Override
  public Map<String, Supplier<TypedCheckout>> variantSuppliers() {
    return Map.of();
  }

  @Override
  public Supplier<TypedCheckout> defaultVariantSupplier() {
    return null;
  }

  @Override
  public TypedCheckout createProxy(FlagProvider flagProvider,
      Map<String, Supplier<TypedCheckout>> variants, Supplier<TypedCheckout> defaultVariant) {
    return createProxy(flagProvider, variants, defaultVariant, DispatchHookNotifier.NOOP);
  }

  @Override
  public TypedCheckout createProxy(FlagProvider flagProvider,
      Map<String, Supplier<TypedCheckout>> variants, Supplier<TypedCheckout> defaultVariant,
      DispatchHookNotifier notifier) {
    Map<Integer, Supplier<TypedCheckout>> integerVariants = new HashMap<>();
    variants.forEach((k, v) -> integerVariants.put(Integer.parseInt(k), v));
    return new TypedCheckout_FlagZenProxy(flagProvider, integerVariants, defaultVariant, FallbackStrategy.EXCEPTION, notifier);
  }

  @Override
  public int metadataVersion() {
    return 2;
  }
}
