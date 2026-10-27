package com.example.proc;

import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.*;
import javax.lang.model.type.*;
import javax.tools.Diagnostic;
import java.util.Set;

@SupportedAnnotationTypes("com.flagzen.Variant")
public class FeatureReadProbe extends AbstractProcessor {

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment env) {
        for (TypeElement ann : annotations) {
            for (Element e : env.getElementsAnnotatedWith(ann)) {
                for (AnnotationMirror am : e.getAnnotationMirrors()) {
                    am.getElementValues().forEach((k, v) -> {
                        if (!k.getSimpleName().contentEquals("of")) {
                            return;
                        }
                        TypeMirror target = (TypeMirror) v.getValue();
                        Element targetEl = processingEnv.getTypeUtils().asElement(target);
                        boolean hasFeature = targetEl.getAnnotationMirrors().stream()
                                .anyMatch(m -> m.getAnnotationType().toString().equals("com.flagzen.Feature"));
                        String key = targetEl.getAnnotationMirrors().stream()
                                .filter(m -> m.getAnnotationType().toString().equals("com.flagzen.Feature"))
                                .flatMap(m -> m.getElementValues().values().stream())
                                .map(av -> String.valueOf(av.getValue()))
                                .findFirst().orElse("<none>");
                        processingEnv.getMessager().printMessage(Diagnostic.Kind.NOTE,
                                "PROBE target=" + target + " kind=" + targetEl.getKind()
                                        + " hasFeature=" + hasFeature + " flagKey=" + key);
                    });
                }
            }
        }
        return false;
    }
}
