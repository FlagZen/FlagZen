package com.flagzen.processor;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;

/**
 * Answers exactly one question about one variant class: can the FEATURE'S OWN package
 * hold a compiled reference to it.
 *
 * <p>This exists because the feature's generated metadata lives in the feature's package
 * and bakes a {@code X::new} supplier for each of the feature's own variants. For a
 * top-level package-private variant declared in ANOTHER package -- one library, an api
 * package and an impl package -- that reference is not compilable, and the author meets
 * it as a javac error inside generated code they never wrote. The answer here is an
 * INPUT to generation, so the uncompilable reference is never emitted. It is not a
 * validation: nothing is refused that was not already refused, and a variant withheld
 * here stays reachable through the contribution generated in its OWN package (ADR-031).
 *
 * <p>The predicate is keyed on the PROPERTY, never on a name or a package differing:
 *
 * <ul>
 *   <li>the variant's package equals the feature's package -- a package-private sibling
 *       is referenceable, which is why same-package variants keep their baked supplier;
 *       or</li>
 *   <li>the variant type AND every enclosing type are {@code public}, and so is its no-arg
 *       constructor -- referenceable, and constructible, from anywhere.</li>
 * </ul>
 *
 * <p>A variant whose type cannot be resolved is reported REFERENCEABLE. That is the
 * pre-existing behaviour, so an unresolvable name degrades to the javac error it always
 * produced rather than to a variant silently dropped from the feature's own metadata.
 */
final class VariantAccessibility {

    private final Elements elements;
    private final String featurePackageName;

    VariantAccessibility(Elements elements, String featurePackageName) {
        this.elements = elements;
        this.featurePackageName = featurePackageName;
    }

    /**
     * Returns whether the feature's own package can reference the named variant class.
     *
     * @param qualifiedVariantClassName canonical name of the variant class
     */
    boolean referenceableFromFeaturePackage(String qualifiedVariantClassName) {
        TypeElement variant = elements.getTypeElement(qualifiedVariantClassName);
        if (variant == null) {
            return true;
        }
        if (featurePackageName.equals(elements.getPackageOf(variant).getQualifiedName().toString())) {
            return true;
        }
        return publicThroughEveryEnclosingType(variant) && hasPublicNoArgConstructor(variant);
    }

    /**
     * Returns whether the no-arg constructor the generated {@code X::new} binds to is public.
     * A public class whose no-arg constructor is package-private is visible from the feature's
     * package but cannot be constructed there.
     */
    private boolean hasPublicNoArgConstructor(TypeElement variant) {
        return ElementFilter.constructorsIn(variant.getEnclosedElements()).stream()
                .anyMatch(constructor -> constructor.getParameters().isEmpty()
                        && constructor.getModifiers().contains(Modifier.PUBLIC));
    }

    /**
     * Returns whether this type and every type enclosing it are public. A public nested
     * type inside a package-private outer type is not referenceable from another package,
     * so the whole chain has to be walked rather than just the type itself.
     */
    private boolean publicThroughEveryEnclosingType(TypeElement variant) {
        Element current = variant;
        while (current != null && current.getKind() != ElementKind.PACKAGE) {
            if (!current.getModifiers().contains(Modifier.PUBLIC)) {
                return false;
            }
            current = current.getEnclosingElement();
        }
        return true;
    }
}
