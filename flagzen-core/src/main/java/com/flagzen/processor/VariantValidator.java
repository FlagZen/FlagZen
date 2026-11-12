package com.flagzen.processor;

import com.flagzen.CloseTo;
import com.flagzen.FeatureType;
import com.flagzen.Variant;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.lang.model.util.Elements;
import javax.tools.Diagnostic;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.DoublePredicate;
import java.util.function.IntPredicate;
import java.util.function.LongPredicate;
import java.util.function.Predicate;

/**
 * Validates variant annotations and models during annotation processing.
 * Package-private — used only by {@link FlagZenProcessor}.
 */
class VariantValidator {

    static final String WARN_UNUSED_VARIANT_OPTION = "flagzen.warn.unusedVariant";

    /**
     * The project-wide declaration that this compilation is cross-module throughout
     * (ADR-032). Package-private {@code static final String} rather than a local literal
     * because {@link FlagZenProcessor}'s {@code @SupportedOptions} needs a compile-time
     * constant, and an option no processor claims is one javac reports as unread.
     */
    static final String CROSS_MODULE_VARIANTS_OPTION = "flagzen.crossModuleVariants";

    private static final String UNUSED_VARIANT_SUPPRESSION = "flagzen:unused-variant";

    /**
     * The per-feature declaration, carried on the {@code @Feature} interface itself.
     *
     * <p>A key of its own, never {@link #UNUSED_VARIANT_SUPPRESSION}: a
     * warning-suppression key that also downgraded an error's severity would let an author
     * suppress noise and lose the REQUIRED totality guarantee they never agreed to give
     * up (ADR-032).
     */
    private static final String CROSS_MODULE_SUPPRESSION = "flagzen:cross-module-variants";

    private static final Map<FeatureType, List<String>> WRONG_ATTR_LABELS = Map.of(
            FeatureType.INT, List.of("string", "long", "double", "boolean"),
            FeatureType.LONG, List.of("string", "integer", "double", "boolean"),
            FeatureType.DOUBLE, List.of("string", "integer", "long", "boolean"),
            FeatureType.BOOLEAN, List.of("string", "integer", "long", "double"),
            FeatureType.STRING, List.of("boolean", "integer", "long", "double")
    );

    private final ProcessingEnvironment processingEnv;

    VariantValidator(ProcessingEnvironment processingEnv) {
        this.processingEnv = processingEnv;
    }

    boolean hasDuplicateVariantValues(List<VariantModel> variants, String flagKey,
                                      TypeElement featureElement) {
        Map<String, List<String>> valueToClassNames = new HashMap<>();
        for (VariantModel variant : variants) {
            if (!variant.carriesValue()) {
                continue;
            }
            String simpleName = variant.qualifiedClassName()
                    .substring(variant.qualifiedClassName().lastIndexOf('.') + 1);
            String key = variant.variantKeyLiteral();
            valueToClassNames
                    .computeIfAbsent(key, k -> new ArrayList<>())
                    .add(simpleName);
        }
        boolean foundDuplicate = false;
        for (Map.Entry<String, List<String>> entry : valueToClassNames.entrySet()) {
            if (entry.getValue().size() > 1) {
                String classNames = String.join(" and ", entry.getValue());
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.ERROR,
                        "Duplicate @Variant(\"" + entry.getKey() + "\") for feature \""
                                + flagKey + "\". Found on: " + classNames,
                        featureElement
                );
                foundDuplicate = true;
            }
        }
        return foundDuplicate;
    }

    boolean hasDuplicateOrderValues(List<VariantModel> variants, String flagKey,
                                     TypeElement featureElement) {
        Map<Integer, List<String>> orderToClassNames = new HashMap<>();
        for (VariantModel variant : variants) {
            if (variant.order() == Integer.MAX_VALUE) {
                continue;
            }
            String simpleName = variant.qualifiedClassName()
                    .substring(variant.qualifiedClassName().lastIndexOf('.') + 1);
            orderToClassNames
                    .computeIfAbsent(variant.order(), k -> new ArrayList<>())
                    .add(simpleName);
        }
        boolean foundDuplicate = false;
        for (Map.Entry<Integer, List<String>> entry : orderToClassNames.entrySet()) {
            if (entry.getValue().size() > 1) {
                String classNames = String.join(" and ", entry.getValue());
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.ERROR,
                        "Duplicate order value " + entry.getKey() + " for feature \""
                                + flagKey + "\". Found on: " + classNames,
                        featureElement
                );
                foundDuplicate = true;
            }
        }
        return foundDuplicate;
    }

    /**
     * Enforces the documented rule that {@code order} is required whenever the evaluation
     * sequence of a feature's conditions is not otherwise fixed: reports an ERROR on every
     * variant class that declares no order when the feature mixes exact matches and
     * conditions, or declares two or more conditions.
     *
     * <p>Without it, which of two overlapping candidates answers a value is decided by a
     * default the author never wrote: an unordered variant silently sorts last, and
     * unordered conditions run in source order, which javac does not promise. A feature of
     * exact matches alone, or with a single condition, keeps {@code order} optional.
     *
     * @return true when an error was reported
     */
    boolean hasUnorderedVariantAmongMixedDispatch(List<VariantModel> variants, String flagKey) {
        long conditions = variants.stream().filter(v -> v.condition() != null).count();
        boolean hasExactMatch = variants.stream().anyMatch(v -> v.condition() == null);
        String reason;
        if (conditions > 0 && hasExactMatch) {
            reason = "The feature mixes exact matches and conditions";
        } else if (conditions > 1) {
            reason = "The feature has several conditions";
        } else {
            return false;
        }
        Set<String> reported = new LinkedHashSet<>();
        for (VariantModel variant : variants) {
            if (variant.order() != Integer.MAX_VALUE || !reported.add(variant.qualifiedClassName())) {
                continue;
            }
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Variant " + variant.qualifiedClassName() + " of feature \"" + flagKey
                            + "\" declares no order. " + reason + ", "
                            + "so every variant must declare order = <n> to fix which one is evaluated "
                            + "first (ascending, first match wins)." + sugarHint(variant),
                    processingEnv.getElementUtils().getTypeElement(variant.qualifiedClassName()));
        }
        return !reported.isEmpty();
    }

    /**
     * {@code @WhenTrue} and {@code @WhenFalse} have no {@code order} attribute, so a BOOLEAN
     * exact-match variant is told which declaration carries one. A condition variant is
     * already a {@code @Variant} and could never have been written as the sugar.
     */
    private static String sugarHint(VariantModel variant) {
        if (variant.featureType() != FeatureType.BOOLEAN || variant.condition() != null) {
            return "";
        }
        return " @WhenTrue and @WhenFalse cannot declare an order; write @Variant(booleanValue = "
                + variant.booleanVariantValue() + ", order = <n>) instead.";
    }

    boolean hasOverlappingCloseToRanges(List<VariantModel> variants,
                                         TypeElement featureElement) {
        List<VariantModel> doubleVariants = variants.stream()
                .filter(v -> v.featureType() == FeatureType.DOUBLE && v.carriesValue())
                .toList();

        boolean foundOverlap = false;

        // Check intra-class overlaps first (within same variant class)
        Map<String, List<VariantModel>> byClass = new HashMap<>();
        for (VariantModel v : doubleVariants) {
            byClass.computeIfAbsent(v.qualifiedClassName(), k -> new ArrayList<>()).add(v);
        }
        for (Map.Entry<String, List<VariantModel>> entry : byClass.entrySet()) {
            List<VariantModel> classVariants = entry.getValue();
            if (classVariants.size() < 2) {
                continue;
            }
            String simpleName = entry.getKey().substring(entry.getKey().lastIndexOf('.') + 1);
            for (int i = 0; i < classVariants.size(); i++) {
                for (int j = i + 1; j < classVariants.size(); j++) {
                    if (rangesOverlap(classVariants.get(i), classVariants.get(j))) {
                        processingEnv.getMessager().printMessage(
                                Diagnostic.Kind.ERROR,
                                "Overlapping @CloseTo ranges within variant " + simpleName
                                        + ": " + formatRange(classVariants.get(i))
                                        + " and " + formatRange(classVariants.get(j))
                                        + ". Consider: reduce delta or remove the redundant entry.",
                                featureElement
                        );
                        foundOverlap = true;
                    }
                }
            }
        }

        // Check inter-class overlaps (across different variant classes)
        for (int i = 0; i < doubleVariants.size(); i++) {
            for (int j = i + 1; j < doubleVariants.size(); j++) {
                VariantModel v1 = doubleVariants.get(i);
                VariantModel v2 = doubleVariants.get(j);
                if (v1.qualifiedClassName().equals(v2.qualifiedClassName())) {
                    continue;
                }
                if (rangesOverlap(v1, v2)) {
                    String name1 = v1.qualifiedClassName()
                            .substring(v1.qualifiedClassName().lastIndexOf('.') + 1);
                    String name2 = v2.qualifiedClassName()
                            .substring(v2.qualifiedClassName().lastIndexOf('.') + 1);
                    processingEnv.getMessager().printMessage(
                            Diagnostic.Kind.ERROR,
                            "Overlapping @CloseTo ranges between " + name1 + " " + formatRange(v1)
                                    + " and " + name2 + " " + formatRange(v2)
                                    + ". Consider: reduce delta or merge variants.",
                            featureElement
                    );
                    foundOverlap = true;
                }
            }
        }

        return foundOverlap;
    }

    boolean hasIncompleteVariantCoverage(List<VariantModel> variants,
                                          List<String> variantEnumValues,
                                          String flagKey,
                                          TypeElement featureElement) {
        Set<String> coveredValues = coveredVariantValues(variants);
        boolean incomplete = false;
        for (String enumValue : variantEnumValues) {
            if (!coveredValues.contains(enumValue)) {
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.ERROR,
                        "Feature \"" + flagKey + "\" uses REQUIRED fallback but variant "
                                + enumValue + " has no implementation.",
                        featureElement
                );
                incomplete = true;
            }
        }
        return incomplete;
    }

    /**
     * Returns true when this feature's author declared that its variants arrive from other
     * modules -- through {@code @SuppressWarnings("flagzen:cross-module-variants")} on the
     * interface, or through the project-wide {@code -Aflagzen.crossModuleVariants=on}.
     *
     * <p>Read off the feature interface being validated, never off the compilation or the
     * round: the declaration is a promise one author makes about one feature, and reading
     * it per compilation would let that declaration silently remove a sibling feature's
     * compile-time totality.
     */
    boolean crossModuleVariantsDeclared(TypeElement featureElement) {
        return "on".equals(processingEnv.getOptions().get(CROSS_MODULE_VARIANTS_OPTION))
                || warningSuppressedOnFeature(featureElement, CROSS_MODULE_SUPPRESSION);
    }

    /**
     * Reports, as a WARNING, that a declared cross-module feature still owes
     * implementations for some of its declared values, and that its REQUIRED coverage is
     * now decided at startup.
     *
     * <p>Not silence. REQUIRED is a promise of totality and this author has just been
     * allowed to compile without proving it, so they must learn that the promise now rests
     * on a startup check rather than on javac. Restates
     * {@link #hasIncompleteVariantCoverage}'s vocabulary at WARNING severity, so one rule
     * has one language on both sides of the compile/startup split (ADR-032).
     */
    void warnDeferredVariantCoverage(List<VariantModel> variants,
                                     List<String> variantEnumValues,
                                     String flagKey,
                                     String interfaceName,
                                     TypeElement featureElement) {
        Set<String> coveredValues = coveredVariantValues(variants);
        List<String> missing = variantEnumValues.stream()
                .filter(value -> !coveredValues.contains(value))
                .toList();
        if (missing.isEmpty()) {
            return;
        }
        List<String> implemented = variantEnumValues.stream().filter(coveredValues::contains).toList();
        processingEnv.getMessager().printMessage(
                Diagnostic.Kind.WARNING,
                "WHAT: feature \"" + flagKey + "\" (" + interfaceName + ") uses REQUIRED fallback "
                        + "and declares the variant value(s) " + String.join(", ", missing)
                        + " that this compilation implements nowhere; implemented: "
                        + (implemented.isEmpty() ? "(none)" : String.join(", ", implemented)) + ". "
                        + "WHY: the feature declares that its variants arrive from other modules, so "
                        + "its own compilation can no longer prove the totality REQUIRED promises; "
                        + "that coverage check is therefore deferred and is made at startup, once the "
                        + "contributing modules are on the classpath. "
                        + "HOW: write a @Variant in any module for each value listed above, or give "
                        + "the feature a @DefaultVariant to answer for them, or remove the value from "
                        + "the Variant enum when nothing is meant to serve it -- otherwise the "
                        + "application will be refused when it starts.",
                featureElement
        );
    }

    void warnUnimplementedVariants(List<VariantModel> variants,
                                    List<String> variantEnumValues,
                                    String interfaceName,
                                    TypeElement featureElement) {
        if (unusedVariantWarningSuppressed(featureElement)) {
            return;
        }
        Set<String> coveredValues = coveredVariantValues(variants);
        String implementedValues = String.join(", ",
                variantEnumValues.stream().filter(coveredValues::contains).toList());
        for (String enumValue : variantEnumValues) {
            if (!coveredValues.contains(enumValue)) {
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.WARNING,
                        "[flagzen] " + interfaceName + ".Variant." + enumValue
                                + " has no @Variant implementation (implemented: "
                                + implementedValues + ")",
                        featureElement
                );
            }
        }
    }

    /**
     * A declared cross-module feature is also silent about unused variants: that warning
     * tells the author a declared value is implemented by nobody and is probably dead,
     * which for such a feature reports the normal arrangement as a mistake, once per
     * declared value, in the one compilation that can never see the implementations.
     * Noise of that kind is what makes an author suppress warnings wholesale.
     */
    private boolean unusedVariantWarningSuppressed(TypeElement featureElement) {
        return warningDisabledByOption()
                || warningSuppressedOnFeature(featureElement, UNUSED_VARIANT_SUPPRESSION)
                || crossModuleVariantsDeclared(featureElement);
    }

    private boolean warningDisabledByOption() {
        return "off".equals(processingEnv.getOptions().get(WARN_UNUSED_VARIANT_OPTION));
    }

    private boolean warningSuppressedOnFeature(TypeElement featureElement, String key) {
        SuppressWarnings suppression = featureElement.getAnnotation(SuppressWarnings.class);
        return suppression != null && List.of(suppression.value()).contains(key);
    }

    private Set<String> coveredVariantValues(List<VariantModel> variants) {
        Set<String> coveredValues = new HashSet<>();
        for (VariantModel variant : variants) {
            if (variant.carriesValue()) {
                coveredValues.add(variant.variantValue());
            }
        }
        return coveredValues;
    }

    boolean hasIncompleteBooleanCoverage(List<VariantModel> variants, String flagKey,
                                          TypeElement featureElement) {
        boolean hasTrue = false;
        boolean hasFalse = false;
        for (VariantModel variant : variants) {
            if (variant.featureType() == FeatureType.BOOLEAN && variant.carriesValue()) {
                if (variant.booleanVariantValue()) {
                    hasTrue = true;
                } else {
                    hasFalse = true;
                }
            }
        }
        boolean incomplete = false;
        if (!hasTrue) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Feature \"" + flagKey + "\" uses REQUIRED fallback with BOOLEAN type "
                            + "but is missing a variant for true. "
                            + "Add a @WhenTrue or @Variant(booleanValue = true) variant, "
                            + "or add a @DefaultVariant.",
                    featureElement
            );
            incomplete = true;
        }
        if (!hasFalse) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Feature \"" + flagKey + "\" uses REQUIRED fallback with BOOLEAN type "
                            + "but is missing a variant for false. "
                            + "Add a @WhenFalse or @Variant(booleanValue = false) variant, "
                            + "or add a @DefaultVariant.",
                    featureElement
            );
            incomplete = true;
        }
        return incomplete;
    }

    boolean hasTypeMismatch(Variant annotation, FeatureType featureType,
                             String variantName, String flagKey, Element variantElement) {
        boolean hasString = annotation.value().length > 0;
        boolean hasInt = annotation.intValue().length > 0;
        boolean hasLong = annotation.longValue().length > 0;
        boolean hasDouble = annotation.doubleValue().length > 0;
        boolean hasBoolean = annotation.booleanValue().length > 0;

        return switch (featureType) {
            case INT -> checkMismatch("intValue",
                    hasString, hasLong, hasDouble, hasBoolean,
                    variantName, flagKey, featureType, variantElement);
            case LONG -> checkMismatch("longValue",
                    hasString, hasInt, hasDouble, hasBoolean,
                    variantName, flagKey, featureType, variantElement);
            case DOUBLE -> checkMismatch("doubleValue (with @CloseTo)",
                    hasString, hasInt, hasLong, hasBoolean,
                    variantName, flagKey, featureType, variantElement);
            case BOOLEAN -> checkMismatch("booleanValue or @WhenTrue/@WhenFalse",
                    hasString, hasInt, hasLong, hasDouble,
                    variantName, flagKey, featureType, variantElement);
            case STRING -> checkMismatch("value",
                    hasBoolean, hasInt, hasLong, hasDouble,
                    variantName, flagKey, featureType, variantElement);
        };
    }

    /**
     * Reports an ERROR for a {@code @CloseTo} whose value or delta is NaN, or whose delta
     * is negative.
     *
     * <p>NaN equals nothing, so it cannot be matched consistently: the value-map proxy
     * parses a flag spelled {@code "NaN"} into a key equal to it, while the ordered proxy
     * compares distances and never matches. The same annotation would dispatch differently
     * depending on whether some other variant declares an order. A negative delta splits
     * the same way: no distance is below it, yet the value map still matches the exact value.
     *
     * @return true when an error was reported
     */
    boolean hasInvalidCloseTo(Variant annotation, FeatureType featureType, String variantName,
                          Element variantElement) {
        if (featureType != FeatureType.DOUBLE) {
            return false;
        }
        boolean found = false;
        for (CloseTo closeTo : annotation.doubleValue()) {
            if (Double.isNaN(closeTo.value()) || Double.isNaN(closeTo.delta())) {
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.ERROR,
                        "@CloseTo on variant " + variantName + " has a NaN "
                                + (Double.isNaN(closeTo.value()) ? "value" : "delta")
                                + ". NaN equals no flag value, so it would match a flag spelled \"NaN\""
                                + " under value dispatch and never under ordered dispatch. Use a finite"
                                + " value and a positive delta.",
                        variantElement);
                found = true;
            } else if (closeTo.delta() < 0) {
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.ERROR,
                        "@CloseTo on variant " + variantName + " has a negative delta (" + closeTo.delta()
                                + "). No distance is below a negative delta, so the variant would never"
                                + " match under ordered dispatch while value dispatch still matched its"
                                + " exact value. Use a delta of zero or more.",
                        variantElement);
                found = true;
            }
        }
        return found;
    }

    void validateVariantValuesAgainstEnum(List<VariantModel> variants,
                                           List<String> validValues,
                                           String interfaceName) {
        for (VariantModel variant : variants) {
            if (variant.carriesValue() && !validValues.contains(variant.variantValue())) {
                String validValuesStr = String.join(", ", validValues);
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.ERROR,
                        "@Variant(\"" + variant.variantValue() + "\") does not match any value in "
                                + interfaceName + ".Variant. Valid values: " + validValuesStr
                );
            }
        }
    }

    /**
     * Returns why the feature's generated proxy could not construct this condition predicate
     * as {@code new P()} and assign it to a field of the feature type's predicate type, or
     * null when it can.
     *
     * <p>Reports nothing, so a caller that sees the same predicate twice -- the feature pass
     * and the contribution pass in one module -- can report it once.
     *
     * @param predicateMirror the class named in {@code matches} or {@code notMatches}
     * @param featureType     the flag type of the feature the variant targets
     * @param featurePackage  the package of the feature's generated proxy, or null when no
     *                        proxy of this compilation will construct the predicate
     */
    String predicateProblem(TypeMirror predicateMirror, FeatureType featureType, String featurePackage) {
        if (!(processingEnv.getTypeUtils().asElement(predicateMirror) instanceof TypeElement predicate)) {
            return null;
        }
        String name = "Predicate class " + predicate.getQualifiedName();
        ElementKind kind = predicate.getKind();
        if ((kind != ElementKind.CLASS && kind != ElementKind.RECORD)
                || predicate.getModifiers().contains(Modifier.ABSTRACT)) {
            return name + " must not be abstract and must have an accessible no-arg constructor.";
        }
        for (Element current = predicate; current instanceof TypeElement; current = current.getEnclosingElement()) {
            if (current.getModifiers().contains(Modifier.PRIVATE)) {
                return name + " must not be private, nor nested in a private class: the feature's"
                        + " generated proxy constructs it.";
            }
        }
        if (kind == ElementKind.CLASS && predicate.getEnclosingElement() instanceof TypeElement
                && !predicate.getModifiers().contains(Modifier.STATIC)) {
            return name + " must be static: an inner class needs an enclosing instance, and the"
                    + " feature's generated proxy constructs it with new.";
        }
        TypeMirror expected = expectedPredicateType(featureType);
        if (!processingEnv.getTypeUtils().isAssignable(predicateMirror, expected)) {
            return name + " must implement " + expected + " for feature type " + featureType + ".";
        }
        ExecutableElement noArgConstructor = ElementFilter.constructorsIn(predicate.getEnclosedElements())
                .stream()
                .filter(c -> c.getParameters().isEmpty() && !c.getModifiers().contains(Modifier.PRIVATE))
                .findFirst()
                .orElse(null);
        if (noArgConstructor == null) {
            return name + " must have an accessible no-arg constructor.";
        }
        for (TypeMirror thrown : noArgConstructor.getThrownTypes()) {
            if (isChecked(thrown)) {
                return name + " must not declare the checked exception " + thrown
                        + " on its no-arg constructor.";
            }
        }
        if (featurePackage != null && !new VariantAccessibility(processingEnv.getElementUtils(), featurePackage)
                .referenceableFromFeaturePackage(predicate.getQualifiedName().toString())) {
            return name + " must be accessible from the feature's package " + featurePackage
                    + ": the feature's generated proxy constructs it. Make the class, every class"
                    + " enclosing it and its no-arg constructor public, or move it into package "
                    + featurePackage + ".";
        }
        return null;
    }

    /**
     * The type of the field the ordered proxy holds a predicate in: {@code Predicate<String>}
     * or {@code Predicate<Boolean>} for the object-valued types, the primitive specialisation
     * for the numeric ones. A predicate is valid exactly when it is assignable to it.
     */
    private TypeMirror expectedPredicateType(FeatureType featureType) {
        Elements elements = processingEnv.getElementUtils();
        return switch (featureType) {
            case INT -> elements.getTypeElement(IntPredicate.class.getCanonicalName()).asType();
            case LONG -> elements.getTypeElement(LongPredicate.class.getCanonicalName()).asType();
            case DOUBLE -> elements.getTypeElement(DoublePredicate.class.getCanonicalName()).asType();
            case BOOLEAN -> predicateOf(Boolean.class);
            case STRING -> predicateOf(String.class);
        };
    }

    private TypeMirror predicateOf(Class<?> argument) {
        Elements elements = processingEnv.getElementUtils();
        return processingEnv.getTypeUtils().getDeclaredType(
                elements.getTypeElement(Predicate.class.getCanonicalName()),
                elements.getTypeElement(argument.getCanonicalName()).asType());
    }

    /**
     * Returns whether a thrown type is a checked exception: neither a
     * {@link RuntimeException} nor an {@link Error}. A generated {@code X::new} or
     * {@code new X()} cannot call a constructor that declares one.
     */
    boolean isChecked(TypeMirror thrown) {
        Elements elements = processingEnv.getElementUtils();
        TypeMirror runtimeException = elements.getTypeElement(RuntimeException.class.getCanonicalName()).asType();
        TypeMirror error = elements.getTypeElement(Error.class.getCanonicalName()).asType();
        return !processingEnv.getTypeUtils().isSubtype(thrown, runtimeException)
                && !processingEnv.getTypeUtils().isSubtype(thrown, error);
    }

    private boolean checkMismatch(String correctAttrName,
                                   boolean hasString, boolean hasAlt1, boolean hasAlt2, boolean hasAlt3,
                                   String variantName, String flagKey,
                                   FeatureType featureType, Element variantElement) {
        // Any wrong-type attribute is an error, also beside the right one: there it would
        // otherwise be ignored in silence, and the value the author wrote would mean nothing.
        boolean hasWrongAttr = hasString || hasAlt1 || hasAlt2 || hasAlt3;
        if (hasWrongAttr) {
            String wrongAttrDesc = describeWrongAttributes(hasString, hasAlt1, hasAlt2, hasAlt3, featureType);
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Type mismatch on variant " + variantName + " for feature \""
                            + flagKey + "\" (type " + featureType + "): "
                            + wrongAttrDesc + " value attribute used. "
                            + "Use " + correctAttrName + " instead.",
                    variantElement
            );
            return true;
        }
        return false;
    }

    private String describeWrongAttributes(boolean hasString, boolean hasAlt1, boolean hasAlt2,
                                            boolean hasAlt3, FeatureType featureType) {
        List<String> labels = WRONG_ATTR_LABELS.get(featureType);
        boolean[] flags = {hasString, hasAlt1, hasAlt2, hasAlt3};
        List<String> wrong = new ArrayList<>();
        for (int i = 0; i < flags.length; i++) {
            if (flags[i]) {
                wrong.add(labels.get(i));
            }
        }
        return wrong.isEmpty() ? "wrong" : String.join("/", wrong);
    }

    private boolean rangesOverlap(VariantModel v1, VariantModel v2) {
        double distance = Math.abs(v1.doubleVariantValue() - v2.doubleVariantValue());
        double combinedDelta = v1.doubleDelta() + v2.doubleDelta();
        return distance < combinedDelta;
    }

    private String formatRange(VariantModel v) {
        double low = v.doubleVariantValue() - v.doubleDelta();
        double high = v.doubleVariantValue() + v.doubleDelta();
        return "[" + low + ", " + high + "]";
    }
}
