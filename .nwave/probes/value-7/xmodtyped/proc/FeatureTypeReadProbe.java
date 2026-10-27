package probe.proc;

import com.flagzen.Feature;
import com.flagzen.Variant;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.MirroredTypeException;
import javax.lang.model.type.TypeMirror;
import javax.tools.Diagnostic;
import java.util.Set;

/** Probe B: can a CONTRIBUTING module's processor read @Feature(type=) off a
 *  feature interface that exists only as a precompiled classpath element? */
public class FeatureTypeReadProbe extends AbstractProcessor {

    @Override public Set<String> getSupportedAnnotationTypes() { return Set.of("com.flagzen.Variant"); }
    @Override public SourceVersion getSupportedSourceVersion() { return SourceVersion.latestSupported(); }

    @Override public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (roundEnv.processingOver()) return true;
        for (Element element : roundEnv.getElementsAnnotatedWith(Variant.class)) {
            Variant v = element.getAnnotation(Variant.class);
            TypeMirror target = null;
            try { v.of(); } catch (MirroredTypeException e) { target = e.getTypeMirror(); }
            note("variant element = " + element + "  intValue.length=" + v.intValue().length
                    + "  value.length=" + v.value().length);
            if (target == null) { note("TARGET MIRROR = null"); continue; }
            TypeElement targetElement = (TypeElement) processingEnv.getTypeUtils().asElement(target);
            note("target element = " + targetElement + "  kind=" + targetElement.getKind()
                    + "  fromSourceRound=" + roundEnv.getRootElements().contains(targetElement));
            Feature f = targetElement.getAnnotation(Feature.class);
            if (f == null) {
                note("MEASURED: @Feature off a CLASSPATH element is NULL -- type() unreadable");
            } else {
                note("MEASURED: @Feature readable from classpath element: value=" + f.value()
                        + " type=" + f.type() + " fallback=" + f.fallback());
            }
            note("variant interfaces = " + ((TypeElement) element).getInterfaces());
            note("enclosing package of variant = " + processingEnv.getElementUtils().getPackageOf(element));
        }
        return true;
    }

    private void note(String m) {
        processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE, "[PROBE-B] " + m);
    }
}
