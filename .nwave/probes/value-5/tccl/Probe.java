import com.flagzen.FlagZenException;
import com.flagzen.spi.FeatureMetadata;
import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.ServiceLoader;

public class Probe {
    static List<String> providers() {
        List<String> names = new ArrayList<>();
        @SuppressWarnings("rawtypes")
        ServiceLoader<FeatureMetadata> loader = ServiceLoader.load(FeatureMetadata.class);
        for (FeatureMetadata<?> m : loader) {
            names.add(m.getClass().getName() + "|" + m.featureType().getName()
                    + "|identity=" + (m instanceof FeatureMetadata)
                    + "|ifaceCL=" + m.getClass().getInterfaces()[0].getClassLoader());
        }
        names.sort(null);
        return names;
    }

    public static void main(String[] args) throws Exception {
        System.out.println("STEP1 baseline TCCL providers: " + providers());

        ClassLoader original = Thread.currentThread().getContextClassLoader();
        URL extra = new File(args[0]).toURI().toURL();
        URLClassLoader child = new URLClassLoader(new URL[]{extra}, original);
        Thread.currentThread().setContextClassLoader(child);
        try {
            List<String> withExtra = providers();
            System.out.println("STEP2 with child TCCL providers: " + withExtra);
            System.out.println("STEP2 count=" + withExtra.size());

            // simulate the refusal: throw FlagZenException while the child loader is active,
            // from code that ran against a child-loaded metadata instance
            try {
                for (FeatureMetadata<?> m : ServiceLoader.load(FeatureMetadata.class)) {
                    if (m.flagKey().equals("extra-feature")) {
                        throw new FlagZenException("refusal naming " + m.featureType().getName());
                    }
                }
                System.out.println("STEP3 FAIL: extra provider not found");
            } catch (FlagZenException e) {
                System.out.println("STEP3 caught FlagZenException by app-loader identity: " + e.getMessage());
            }
        } finally {
            Thread.currentThread().setContextClassLoader(original);
            child.close();
        }
        System.out.println("STEP4 after reset providers: " + providers());
    }
}
