package probe.app;
import com.flagzen.FallbackStrategy;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import java.util.Map;
import java.util.function.Supplier;
public class AppMetadata implements FeatureMetadata<AppFeature> {
    public Class<AppFeature> featureType() { return AppFeature.class; }
    public String flagKey() { return "app-feature"; }
    public FallbackStrategy fallbackStrategy() { return FallbackStrategy.NOOP; }
    public Map<String, Supplier<AppFeature>> variantSuppliers() { return Map.of(); }
    public Supplier<AppFeature> defaultVariantSupplier() { return null; }
    public AppFeature createProxy(FlagProvider p, Map<String, Supplier<AppFeature>> v, Supplier<AppFeature> d) { return () -> "app"; }
}
