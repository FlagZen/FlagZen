package probe.extra;
import com.flagzen.FallbackStrategy;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
public class ExtraMetadata implements FeatureMetadata<ExtraFeature> {
    public Class<ExtraFeature> featureType() { return ExtraFeature.class; }
    public String flagKey() { return "extra-feature"; }
    public FallbackStrategy fallbackStrategy() { return FallbackStrategy.REQUIRED; }
    public Map<String, Supplier<ExtraFeature>> variantSuppliers() { return Map.of(); }
    public Supplier<ExtraFeature> defaultVariantSupplier() { return null; }
    public ExtraFeature createProxy(FlagProvider p, Map<String, Supplier<ExtraFeature>> v, Supplier<ExtraFeature> d) { return () -> "extra"; }
    public List<String> declaredVariantValues() { return List.of("CLASSIC","STREAMLINED","PREMIUM"); }
}
