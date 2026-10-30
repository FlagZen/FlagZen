package com.flagzen.processor;

import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.TypeName;

import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.ExecutableType;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Compile-time model of one method the generated proxy must implement for a
 * {@code @Feature} interface.
 *
 * <p>{@code signature} is the overriding declaration with no body, built by JavaPoet from
 * the interface's own {@link ExecutableElement}. It therefore carries the exact parameter
 * and return types (generic, array, nested), varargs, checked exceptions and method type
 * parameters; a signature rebuilt from type NAMES cannot express all of those.
 *
 * @param signature the {@code @Override} declaration, without a body
 */
record MethodModel(MethodSpec signature) {

    /**
     * Collects the methods the proxy of {@code feature} must implement: every abstract
     * and default method the interface declares or inherits, once per signature.
     *
     * <p>Static and private interface methods are skipped -- neither is inherited by an
     * implementing class, so there is nothing to override.
     *
     * <p>Default methods are proxied deliberately, as they always were: the proxy
     * delegates them to the resolved variant, so a variant that overrides a default is
     * dispatched to, and one that does not still runs the interface's default body.
     */
    static List<MethodModel> collect(TypeElement feature, Elements elements, Types types) {
        DeclaredType featureType = (DeclaredType) feature.asType();
        Map<String, ExecutableElement> bySignature = new LinkedHashMap<>();
        for (ExecutableElement method : ElementFilter.methodsIn(elements.getAllMembers(feature))) {
            if (method.getEnclosingElement().getKind() != ElementKind.INTERFACE
                    || method.getModifiers().contains(Modifier.STATIC)
                    || method.getModifiers().contains(Modifier.PRIVATE)) {
                continue;
            }
            String key = signatureKey(method, featureType, types);
            ExecutableElement kept = bySignature.get(key);
            // Two super-interfaces may declare the same method; the proxy implements it
            // once, with the most specific return type, which satisfies both.
            if (kept == null || types.isSubtype(returnType(method, featureType, types),
                    returnType(kept, featureType, types))) {
                bySignature.put(key, method);
            }
        }
        List<MethodModel> methods = new ArrayList<>();
        for (ExecutableElement method : bySignature.values()) {
            methods.add(new MethodModel(MethodSpec.overriding(method, featureType, types).build()));
        }
        return methods;
    }

    private static String signatureKey(ExecutableElement method, DeclaredType featureType, Types types) {
        ExecutableType asMember = (ExecutableType) types.asMemberOf(featureType, method);
        return method.getSimpleName() + asMember.getParameterTypes().stream()
                .map(type -> types.erasure(type).toString())
                .collect(Collectors.joining(",", "(", ")"));
    }

    private static TypeMirror returnType(ExecutableElement method, DeclaredType featureType, Types types) {
        return ((ExecutableType) types.asMemberOf(featureType, method)).getReturnType();
    }

    String name() {
        return signature.name;
    }

    TypeName returnType() {
        return signature.returnType;
    }

    boolean isVoid() {
        return TypeName.VOID.equals(signature.returnType);
    }

    /** The parameter names, comma-separated, as the argument list of a delegating call. */
    String argumentList() {
        return signature.parameters.stream()
                .map(parameter -> parameter.name)
                .collect(Collectors.joining(", "));
    }
}
