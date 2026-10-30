package com.flagzen.processor;

import com.squareup.javapoet.ClassName;

import javax.lang.model.element.TypeElement;
import javax.lang.model.util.Elements;

/**
 * Turns the canonical name of a class in this compilation -- a variant, a default
 * variant, a condition predicate -- back into the JavaPoet type generated code references.
 *
 * <p>Resolves the name to its {@link TypeElement} rather than guessing from its spelling.
 * {@code ClassName.bestGuess} assumes packages are lowercase and classes capitalised, so
 * it rejects a lowercase class ({@code p.lower}) and splits a nested one wrongly; both are
 * legal Java and must generate code that compiles.
 *
 * <p>Built by the processor, which holds the processing environment, and handed to the
 * generators as an input, exactly as {@link VariantAccessibility} is.
 */
final class ClassNames {

    private final Elements elements;

    ClassNames(Elements elements) {
        this.elements = elements;
    }

    /**
     * Returns the type a canonical class name denotes.
     *
     * @param canonicalName canonical name of a class visible to this compilation
     */
    ClassName of(String canonicalName) {
        TypeElement type = elements.getTypeElement(canonicalName);
        // Every name reaching here was read off a TypeElement of this compilation, so it
        // resolves. The guess is kept only so a name that somehow does not resolve fails
        // as it always did, rather than with a new exception.
        return type != null ? ClassName.get(type) : ClassName.bestGuess(canonicalName);
    }
}
