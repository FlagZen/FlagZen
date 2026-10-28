package probe.api;
import com.flagzen.Feature;
import com.flagzen.FeatureType;

@Feature(value = "typed-checkout", type = FeatureType.INT)
public interface TypedCheckout {
    String label();
}
