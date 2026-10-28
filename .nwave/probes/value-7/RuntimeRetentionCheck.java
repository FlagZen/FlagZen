import java.lang.annotation.Annotation;
/** Is @Feature (RetentionPolicy.CLASS) visible to java.lang.reflect at runtime?
 *  Decides whether FeatureMetadata needs a valueType() member at all. */
public class RuntimeRetentionCheck {
    public static void main(String[] a) throws Exception {
        Class<?> c = Class.forName("probe.api.TypedCheckout");
        Annotation[] anns = c.getAnnotations();
        System.out.println("  Class.forName(probe.api.TypedCheckout).getAnnotations() = " + java.util.Arrays.toString(anns));
        System.out.println("  getAnnotation(com.flagzen.Feature) = "
                + c.getAnnotation((Class) Class.forName("com.flagzen.Feature")));
        System.out.println("  MEASURED: runtime CANNOT read @Feature => a FeatureMetadata member is the only runtime channel: "
                + (anns.length == 0));
    }
}
