package com.flagzen.processor;

import com.flagzen.CloseTo;
import com.flagzen.Condition;
import com.flagzen.DefaultVariant;
import com.flagzen.FallbackStrategy;
import com.flagzen.Feature;
import com.flagzen.FeatureType;
import com.flagzen.Variant;
import com.flagzen.Variants;
import com.flagzen.WhenFalse;
import com.flagzen.WhenFalses;
import com.flagzen.WhenTrue;
import com.flagzen.WhenTrues;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedOptions;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.MirroredTypeException;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.ElementFilter;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.StandardLocation;
import java.io.IOException;
import java.io.Writer;
import java.lang.annotation.Annotation;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Annotation processor that validates @Feature/@Variant annotations
 * and generates dispatch proxy classes and metadata via JavaPoet.
 */
@SupportedOptions({
        VariantValidator.WARN_UNUSED_VARIANT_OPTION,
        VariantValidator.CROSS_MODULE_VARIANTS_OPTION
})
public class FlagZenProcessor extends AbstractProcessor {

    private final ProxyGenerator proxyGenerator = new ProxyGenerator();
    private final MetadataGenerator metadataGenerator = new MetadataGenerator();
    private final ContributionGenerator contributionGenerator = new ContributionGenerator();
    private final List<String> metadataClassNames = new ArrayList<>();
    private final List<String> contributionClassNames = new ArrayList<>();
    private final List<String> defaultContributionClassNames = new ArrayList<>();
    /**
     * The qualified names of the variant classes, across rounds, that cannot be constructed
     * through a generated {@code X::new}. Each is reported once, in the round it appears, and
     * then skipped by every pass, so the author meets one error on their class instead of
     * javac errors inside generated files. Names rather than elements, because an element
     * must not be carried from one round into the next.
     */
    private final Set<String> rejectedVariantClassNames = new LinkedHashSet<>();
    /**
     * Every FlagZen-annotated type seen so far, by annotation, as qualified names in the
     * order they appeared. The feature pass reads its variants and defaults from here rather
     * than from one round, so a variant another processor generates in a later round counts.
     */
    private final Map<Class<? extends Annotation>, Set<String>> seenAnnotatedTypes = new LinkedHashMap<>();
    /** Features seen but not yet generated: generation waits until no new variant can appear. */
    private final Set<String> pendingFeatures = new LinkedHashSet<>();
    /** Pending features whose variant-independent, map-based proxy is already written. */
    private final Set<String> featuresWithEarlyProxy = new LinkedHashSet<>();
    /** Whether this round wrote a contribution, which guarantees javac a further round. */
    private boolean contributionWrittenThisRound;
    /** Generated contribution class name to the (class, feature) pair that owns it, across rounds. */
    private final Map<String, String> generatedNameOwners = new LinkedHashMap<>();
    /** Generated proxy class name to the feature that owns it, across rounds. */
    private final Map<String, String> proxyNameOwners = new LinkedHashMap<>();
    private VariantValidator validator;

    @Override
    public synchronized void init(ProcessingEnvironment processingEnv) {
        super.init(processingEnv);
        this.validator = new VariantValidator(processingEnv);
    }

    @Override
    public Set<String> getSupportedAnnotationTypes() {
        return Set.of(
                "com.flagzen.Feature",
                "com.flagzen.Variant",
                "com.flagzen.Variants",
                "com.flagzen.DefaultVariant",
                "com.flagzen.WhenTrue",
                "com.flagzen.WhenTrues",
                "com.flagzen.WhenFalse",
                "com.flagzen.WhenFalses"
        );
    }

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    /**
     * The FlagZen annotations the processor tracks across rounds: everything it claims.
     */
    private static final List<Class<? extends Annotation>> TRACKED_ANNOTATIONS = List.of(
            Feature.class, Variant.class, Variants.class, DefaultVariant.class,
            WhenTrue.class, WhenTrues.class, WhenFalse.class, WhenFalses.class);

    /**
     * A source of annotated elements: one round's, or every round's so far.
     */
    @FunctionalInterface
    private interface AnnotatedElements {
        Set<? extends Element> annotatedWith(Class<? extends Annotation> annotation);
    }

    /**
     * Processes one round.
     *
     * <p>Diagnostics and contributions are per element, so they are made in the round each
     * element appears. A feature's proxy and metadata are not: they bake in every variant
     * of the feature, and another processor may generate one in a later round. So a feature
     * is generated only in the first round that brings no new FlagZen-annotated type --
     * normally the round after the sources, which the contributions generated from them
     * start.
     *
     * <p>Waiting needs a further round, and javac runs one only when a round writes a
     * source file. A round that brings new types but writes no contribution -- a module that
     * publishes features and no variant -- therefore writes each pending feature's proxy at
     * once: with no variant known it is the map-based proxy, which bakes no variant. The
     * metadata still waits for the later round. Nothing is ever written in the final round,
     * where javac warns that a generated file will not be processed.
     */
    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        if (!roundEnv.processingOver() && recordRound(roundEnv)) {
            contributionWrittenThisRound = false;
            rejectUnconstructibleVariantClasses(roundEnv).forEach(element ->
                    rejectedVariantClassNames.add(qualifiedName(element)));
            reportVariantsWithoutFeatureTarget(roundEnv);
            for (Element element : roundEnv.getElementsAnnotatedWith(Feature.class)) {
                if (element.getKind() != ElementKind.INTERFACE) {
                    processingEnv.getMessager().printMessage(
                            Diagnostic.Kind.ERROR,
                            "@Feature can only be applied to interfaces",
                            element
                    );
                } else {
                    pendingFeatures.add(qualifiedName(element));
                }
            }
            processContributions(roundEnv);
            if (contributionWrittenThisRound || writeEarlyProxies()) {
                return true;
            }
        }

        List<String> features = new ArrayList<>(pendingFeatures);
        pendingFeatures.clear();
        for (String feature : features) {
            TypeElement featureElement = processingEnv.getElementUtils().getTypeElement(feature);
            if (featureElement != null) {
                processFeatureElement(featureElement, this::seenAnnotated, featuresWithEarlyProxy.remove(feature));
            }
        }

        if (roundEnv.processingOver()) {
            writeServiceFile();
            writeContributionServiceFile();
            writeDefaultContributionServiceFile();
        }
        return true;
    }

    /**
     * Writes the map-based proxy of every pending feature that has none yet, so javac runs
     * the further round the feature's metadata waits for.
     *
     * <p>Only the checks the proxy itself depends on run here; the rest run once, when the
     * metadata is generated. A feature failing one is left to that pass to report.
     *
     * @return true when at least one proxy was written
     */
    private boolean writeEarlyProxies() {
        boolean written = false;
        for (String name : new ArrayList<>(pendingFeatures)) {
            TypeElement featureElement = processingEnv.getElementUtils().getTypeElement(name);
            if (featureElement == null || featuresWithEarlyProxy.contains(name)
                    || privateOrInPrivateClass(featureElement) || !featureElement.getTypeParameters().isEmpty()) {
                continue;
            }
            Feature feature = featureElement.getAnnotation(Feature.class);
            FeatureModel model = new FeatureModel(getPackageName(featureElement), nameInPackage(featureElement),
                    feature.value(), feature.fallback(), feature.type(),
                    MethodModel.collect(featureElement, processingEnv.getElementUtils(), processingEnv.getTypeUtils()),
                    List.of(), null);
            if (proxyNameClaimedByAnotherFeature(model, featureElement)) {
                pendingFeatures.remove(name);
                continue;
            }
            try {
                proxyGenerator.generateProxy(model, new ClassNames(processingEnv.getElementUtils()))
                        .writeTo(processingEnv.getFiler());
                featuresWithEarlyProxy.add(name);
                written = true;
            } catch (IOException e) {
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.ERROR, "Failed to generate proxy: " + e.getMessage(), featureElement);
                pendingFeatures.remove(name);
            }
        }
        return written;
    }

    /**
     * Records this round's FlagZen-annotated types.
     *
     * @return true when the round brought at least one
     */
    private boolean recordRound(RoundEnvironment roundEnv) {
        boolean any = false;
        for (Class<? extends Annotation> annotation : TRACKED_ANNOTATIONS) {
            for (Element element : roundEnv.getElementsAnnotatedWith(annotation)) {
                seenAnnotatedTypes.computeIfAbsent(annotation, a -> new LinkedHashSet<>())
                        .add(qualifiedName(element));
                any = true;
            }
        }
        return any;
    }

    /**
     * Every type annotated with {@code annotation} in any round so far, resolved afresh in
     * the current round.
     */
    private Set<TypeElement> seenAnnotated(Class<? extends Annotation> annotation) {
        Set<TypeElement> resolved = new LinkedHashSet<>();
        for (String name : seenAnnotatedTypes.getOrDefault(annotation, Set.of())) {
            TypeElement element = processingEnv.getElementUtils().getTypeElement(name);
            if (element != null) {
                resolved.add(element);
            }
        }
        return resolved;
    }

    /** Every FlagZen annotation targets a type, so each annotated element is a type. */
    private static String qualifiedName(Element element) {
        return ((TypeElement) element).getQualifiedName().toString();
    }

    private boolean isRejected(Element element) {
        return rejectedVariantClassNames.contains(qualifiedName(element));
    }

    /**
     * Emits one {@code VariantContribution} per (variant class, target feature) pair for
     * every value-carrying {@code @Variant} in this round.
     *
     * <p>Additive and branch-free: it keys off the {@code @Variant} elements, never off
     * the {@code @Feature} elements, which is exactly why it fires in a module that
     * contains no feature source at all. A same-module variant is emitted identically and
     * deduplicates against the feature's own metadata at startup by class name.
     */
    private void processContributions(RoundEnvironment roundEnv) {
        Map<String, ContributionGenerator.ContributionModel> contributions = new LinkedHashMap<>();
        // The features whose own source is being compiled in THIS round. A variant whose
        // target is in this set was also collected by the feature pass above and baked into
        // that feature's proxy; one outside it reaches the feature only as a compiled jar,
        // and an ordered proxy there can never evaluate it.
        // A feature generated in an earlier round is not among them: its proxy can no
        // longer bake a variant that arrives now.
        Set<String> featuresCompiledHere = new LinkedHashSet<>(pendingFeatures);
        for (Element element : roundEnv.getElementsAnnotatedWith(Variant.class)) {
            collectContribution(element, element.getAnnotation(Variant.class),
                    featuresCompiledHere, contributions);
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(Variants.class)) {
            for (Variant variantAnnotation : element.getAnnotation(Variants.class).value()) {
                collectContribution(element, variantAnnotation, featuresCompiledHere, contributions);
            }
        }
        collectSugarContributions(roundEnv, featuresCompiledHere, contributions);
        contributions.values().forEach(this::generateContribution);
        // The default slot travels on its own SPI, so it is collected separately rather
        // than folded into the key-indexed models above.
        processDefaultContributions(roundEnv, featuresCompiledHere);
    }

    /**
     * Announces the {@code @WhenTrue} and {@code @WhenFalse} sugar alongside
     * {@code @Variant(booleanValue = ...)}.
     *
     * <p>Not an optional extra: the sugar is the form the documentation and the annotation
     * reference teach for a boolean feature, so leaving it silent would make "boolean
     * features extend across modules" false for the way most authors write one.
     * {@code VariantModel.ofBoolean} already yields the canonical {@code "true"} or
     * {@code "false"} key, so this needs no second key path.
     */
    private void collectSugarContributions(RoundEnvironment roundEnv, Set<String> featuresCompiledHere,
                                           Map<String, ContributionGenerator.ContributionModel> contributions) {
        for (Element element : roundEnv.getElementsAnnotatedWith(WhenTrue.class)) {
            collectSugarContribution(element, extractWhenTrueOf(element.getAnnotation(WhenTrue.class)),
                    true, featuresCompiledHere, contributions);
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(WhenTrues.class)) {
            for (WhenTrue annotation : element.getAnnotation(WhenTrues.class).value()) {
                collectSugarContribution(element, extractWhenTrueOf(annotation), true,
                        featuresCompiledHere, contributions);
            }
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(WhenFalse.class)) {
            collectSugarContribution(element, extractWhenFalseOf(element.getAnnotation(WhenFalse.class)),
                    false, featuresCompiledHere, contributions);
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(WhenFalses.class)) {
            for (WhenFalse annotation : element.getAnnotation(WhenFalses.class).value()) {
                collectSugarContribution(element, extractWhenFalseOf(annotation), false,
                        featuresCompiledHere, contributions);
            }
        }
    }

    /**
     * Collects one sugar annotation's contribution. Reports nothing: a misplaced or
     * non-boolean sugar annotation is the feature pass's diagnostic in the same-module
     * case, and reporting it here as well would name one defect twice.
     */
    private void collectSugarContribution(Element element, TypeMirror declaredTarget, boolean booleanValue,
                                          Set<String> featuresCompiledHere,
                                          Map<String, ContributionGenerator.ContributionModel> contributions) {
        TypeElement variantElement = asContributingClass(element);
        if (variantElement == null || isRejected(element)) {
            return;
        }
        TypeElement featureElement = resolveSugarTarget(declaredTarget, variantElement);
        if (featureElement == null) {
            return;
        }
        // A class that does not implement its named target cannot supply one: the generated
        // X::new would not compile as a Supplier of the feature.
        if (!implementsInterface(variantElement, featureElement)) {
            return;
        }
        if (featureElement.getAnnotation(Feature.class).type() != FeatureType.BOOLEAN) {
            // Reported here only for a feature compiled elsewhere: the feature pass makes
            // the same report for one compiled in this round.
            if (!featuresCompiledHere.contains(featureElement.getQualifiedName().toString())) {
                isSugarOnNonBooleanFeature(variantElement, featureElement, booleanValue);
            }
            return;
        }
        List<VariantModel> variants = List.of(VariantModel.ofBoolean(
                variantElement.getQualifiedName().toString(), booleanValue));
        mergeContribution(variantElement, featureElement, variants,
                featuresCompiledHere.contains(featureElement.getQualifiedName().toString()),
                false, contributions);
    }

    /**
     * Resolves the feature a sugar annotation targets: the one its {@code of} names, or,
     * when it names none, the single {@code @Feature} interface the class implements.
     *
     * <p>The inference reads the implemented interfaces rather than this round's feature
     * elements, which is what makes it work in a module that compiles no feature source at
     * all. Returns null when the target is not a feature, or when an {@code of}-less class
     * implements more than one feature and the author's intent is therefore not stated.
     */
    private TypeElement resolveSugarTarget(TypeMirror declaredTarget, TypeElement variantElement) {
        if (declaredTarget != null) {
            return asFeatureInterface(declaredTarget);
        }
        TypeElement onlyFeature = null;
        for (TypeMirror implemented : variantElement.getInterfaces()) {
            TypeElement candidate = asFeatureInterface(implemented);
            if (candidate == null) {
                continue;
            }
            if (onlyFeature != null) {
                return null;
            }
            onlyFeature = candidate;
        }
        return onlyFeature;
    }

    private TypeElement asFeatureInterface(TypeMirror mirror) {
        Element element = processingEnv.getTypeUtils().asElement(mirror);
        if (!(element instanceof TypeElement typeElement)
                || typeElement.getAnnotation(Feature.class) == null
                || privateOrInPrivateClass(typeElement)) {
            return null;
        }
        return typeElement;
    }

    /**
     * Returns whether the type, or any type enclosing it, is private. No generated class can
     * name such a type, so the feature pass refuses it as a feature and every contribution
     * pass skips it as a target rather than emit a reference that cannot compile.
     */
    private static boolean privateOrInPrivateClass(TypeElement type) {
        for (Element current = type; current instanceof TypeElement; current = current.getEnclosingElement()) {
            if (current.getModifiers().contains(Modifier.PRIVATE)) {
                return true;
            }
        }
        return false;
    }

    private void collectContribution(Element element, Variant variantAnnotation,
                                     Set<String> featuresCompiledHere,
                                     Map<String, ContributionGenerator.ContributionModel> contributions) {
        TypeElement variantElement = asContributingClass(element);
        if (variantElement == null || isRejected(element)) {
            return;
        }
        TypeElement featureElement = resolveContributionTarget(variantAnnotation, variantElement);
        if (featureElement == null) {
            return;
        }
        Feature featureAnnotation = featureElement.getAnnotation(Feature.class);
        FeatureType featureType = featureAnnotation.type();
        boolean featureVisible = featuresCompiledHere.contains(
                featureElement.getQualifiedName().toString());
        // The target's declared type is readable off its COMPILED @Feature, which has CLASS
        // retention, so the same diagnostic the feature's own module makes is available in a
        // module that only sees the api jar. Run only when the feature was NOT compiled
        // here: the feature pass above already reports it otherwise, and reporting it twice
        // would make one mistake read as two.
        //
        // Without it the mismatch is not merely unreported: a @Variant declaring the wrong
        // attribute carries no value for the declared type, so it announces nothing and the
        // author's class is silently absent from every dispatch.
        if (!featureVisible && (validator.hasTypeMismatch(variantAnnotation, featureType,
                variantElement.getSimpleName().toString(), featureAnnotation.value(), variantElement)
                || validator.hasInvalidCloseTo(variantAnnotation, featureType,
                variantElement.getSimpleName().toString(), variantElement))) {
            return;
        }
        String qualifiedName = variantElement.getQualifiedName().toString();
        // Reported here only for a feature compiled elsewhere: the feature pass reports the
        // same @Condition otherwise, and reporting it twice would make one mistake read as two.
        ConditionModel conditionModel = extractConditionModel(variantAnnotation, featureType, variantElement,
                null, !featureVisible);
        List<VariantModel> variants = buildValueVariantModels(variantAnnotation, featureType,
                qualifiedName, conditionModel, variantAnnotation.order());
        // A malformed @Variant contributes nothing.
        if (variants == null) {
            return;
        }
        // A condition-only @Variant carries no value and so no supplier, but it is still
        // announced: from another module it is exactly what a startup refusal must see, or
        // it would be ignored without a word.
        boolean conditionWithoutValue = variants.isEmpty()
                && (conditionModel != null || variantAnnotation.order() != Integer.MAX_VALUE);
        if (variants.isEmpty() && !conditionWithoutValue) {
            return;
        }
        mergeContribution(variantElement, featureElement, variants, featureVisible,
                conditionWithoutValue, contributions);
    }

    private void mergeContribution(TypeElement variantElement, TypeElement featureElement,
                                   List<VariantModel> variants, boolean featureVisible,
                                   boolean conditionWithoutValue,
                                   Map<String, ContributionGenerator.ContributionModel> contributions) {
        ContributionGenerator.ContributionModel model = new ContributionGenerator.ContributionModel(
                getPackageName(variantElement),
                variantElement.getQualifiedName().toString(),
                nameInPackage(variantElement),
                getPackageName(featureElement),
                nameInPackage(featureElement),
                variants,
                featureVisible,
                conditionWithoutValue);
        if (claimedByAnotherPair(model.qualifiedContributionClassName(), model.variantQualifiedName(),
                model.featureQualifiedName(), variantElement)) {
            return;
        }
        // The pair is the generation unit: one class may be a @Variant for two features,
        // and a repeated @Variants entry may add further values for the same feature.
        contributions.merge(model.qualifiedContributionClassName(), model,
                ContributionGenerator.ContributionModel::withAdditionalVariants);
    }

    /**
     * Records which (contributing class, feature) pair owns a generated contribution class
     * name, and reports an ERROR when a different pair already owns it.
     *
     * <p>The name encoding keeps the realistic spellings apart, but it cannot be injective
     * while names without an underscore keep their spelling. Without this check a second
     * pair would be merged into the first in silence: its values dispatched to the wrong
     * class, or dropped, or reported at startup as a conflict the author never wrote.
     *
     * @return true when the name is already owned by a different pair
     */
    private boolean claimedByAnotherPair(String generatedName, String contributingClass, String feature,
                                         Element element) {
        String pair = contributingClass + " for feature " + feature;
        String owner = generatedNameOwners.putIfAbsent(generatedName, pair);
        if (owner == null || owner.equals(pair)) {
            return false;
        }
        processingEnv.getMessager().printMessage(
                Diagnostic.Kind.ERROR,
                "WHAT: " + pair + " and " + owner + " map to the same generated contribution class "
                        + generatedName + ". "
                        + "WHY: one generated class can announce only one (class, feature) pair, so "
                        + "the second would be merged into the first and dispatch to the wrong class. "
                        + "HOW: rename one of the classes or packages involved. The generated name joins the"
                        + " class name and the feature's qualified name with '_', so only a name segment that"
                        + " begins or ends with '_', or a package spelled like an enclosing class, can make two"
                        + " different pairs meet.",
                element);
        return true;
    }

    /**
     * Returns the {@code @Variant}-annotated element as a class or record, or null when it
     * is neither. Reports nothing: a misplaced annotation is the feature pass's diagnostic
     * to make.
     */
    private TypeElement asContributingClass(Element element) {
        if (element.getKind() != ElementKind.CLASS && element.getKind() != ElementKind.RECORD) {
            return null;
        }
        return (TypeElement) element;
    }

    /**
     * Resolves the target feature of a {@code @Variant}, whether it was compiled in this
     * module or read from a dependency's jar. {@code @Feature} has CLASS retention, so the
     * target's flag type is readable either way.
     *
     * <p>Returns null -- silently -- for a variant that names no target, targets a
     * non-feature type, or does not implement the feature. Each of those is already the
     * feature pass's diagnostic in the same-module case; duplicating it here would report
     * one defect twice.
     */
    private TypeElement resolveContributionTarget(Variant variantAnnotation, TypeElement variantElement) {
        TypeMirror targetFeature = extractVariantOf(variantAnnotation);
        if (targetFeature == null) {
            return null;
        }
        TypeElement featureElement = (TypeElement) processingEnv.getTypeUtils().asElement(targetFeature);
        if (featureElement == null || featureElement.getAnnotation(Feature.class) == null
                || privateOrInPrivateClass(featureElement)) {
            return null;
        }
        if (!implementsInterface(variantElement, featureElement)) {
            return null;
        }
        return featureElement;
    }

    private void generateContribution(ContributionGenerator.ContributionModel model) {
        try {
            contributionGenerator.generateContribution(model).writeTo(processingEnv.getFiler());
            contributionClassNames.add(model.qualifiedContributionClassName());
            contributionWrittenThisRound = true;
        } catch (IOException e) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Failed to generate variant contribution for " + model.variantQualifiedName()
                            + ": " + e.getMessage());
        }
    }

    /**
     * Reports every class in this round that carries a variant annotation but cannot be
     * constructed through the {@code X::new} FlagZen generates for it, and returns them so
     * every later pass skips them.
     *
     * <p>Up front and once per class: the same class reaches the feature pass, the
     * contribution pass and possibly several features, and each of those would otherwise
     * emit an uncompilable reference -- the author met the defect as one javac error per
     * generated file, inside code they never wrote.
     */
    private Set<Element> rejectUnconstructibleVariantClasses(RoundEnvironment roundEnv) {
        Map<Element, String> annotated = new LinkedHashMap<>();
        Map<Class<? extends Annotation>, String> annotations = new LinkedHashMap<>();
        annotations.put(Variant.class, "@Variant");
        annotations.put(Variants.class, "@Variant");
        annotations.put(WhenTrue.class, "@WhenTrue");
        annotations.put(WhenTrues.class, "@WhenTrue");
        annotations.put(WhenFalse.class, "@WhenFalse");
        annotations.put(WhenFalses.class, "@WhenFalse");
        annotations.put(DefaultVariant.class, "@DefaultVariant");
        annotations.forEach((type, name) -> roundEnv.getElementsAnnotatedWith(type)
                .forEach(element -> annotated.putIfAbsent(element, name)));

        Set<Element> rejected = new LinkedHashSet<>();
        annotated.forEach((element, annotationName) -> {
            String problem = constructionProblem(element);
            if (problem == null) {
                return;
            }
            String name = element.getSimpleName().toString();
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    annotationName + " on " + name + ": " + name + " " + problem + ". FlagZen creates"
                            + " every variant through a generated " + name + "::new, so a variant must be"
                            + " a concrete, non-private top-level or static nested class (or record) with"
                            + " a non-private no-arg constructor that declares no checked exception.",
                    element);
            rejected.add(element);
        });
        return rejected;
    }

    /**
     * Reports an ERROR on every {@code @Variant} and {@code @DefaultVariant} that names no
     * feature in {@code of}, which the reference documents as required.
     *
     * <p>Every pass resolves a variant through {@code of}, so without this report such an
     * annotation was ignored in silence: nothing was generated and the class never
     * dispatched, with at most an unrelated unused-variant warning. {@code @WhenTrue} and
     * {@code @WhenFalse} are exempt: they infer their feature from the implemented
     * interface.
     */
    private void reportVariantsWithoutFeatureTarget(RoundEnvironment roundEnv) {
        for (Element element : roundEnv.getElementsAnnotatedWith(Variant.class)) {
            if (extractVariantOf(element.getAnnotation(Variant.class)) == null) {
                reportMissingFeatureTarget(element, "@Variant");
            }
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(Variants.class)) {
            for (Variant variantAnnotation : element.getAnnotation(Variants.class).value()) {
                if (extractVariantOf(variantAnnotation) == null) {
                    reportMissingFeatureTarget(element, "@Variant");
                    break;
                }
            }
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(DefaultVariant.class)) {
            if (extractDefaultVariantOf(element.getAnnotation(DefaultVariant.class)) == null) {
                reportMissingFeatureTarget(element, "@DefaultVariant");
            }
        }
        reportUninferableSugarTargets(roundEnv);
    }

    /**
     * Reports an ERROR on every {@code @WhenTrue} and {@code @WhenFalse} that names no
     * feature and whose class does not implement exactly one {@code @Feature} interface,
     * so its target cannot be inferred. Both passes would otherwise ignore it in silence.
     */
    private void reportUninferableSugarTargets(RoundEnvironment roundEnv) {
        Map<Element, String> ofLess = new LinkedHashMap<>();
        for (Element element : roundEnv.getElementsAnnotatedWith(WhenTrue.class)) {
            if (extractWhenTrueOf(element.getAnnotation(WhenTrue.class)) == null) {
                ofLess.putIfAbsent(element, "@WhenTrue");
            }
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(WhenTrues.class)) {
            for (WhenTrue annotation : element.getAnnotation(WhenTrues.class).value()) {
                if (extractWhenTrueOf(annotation) == null) {
                    ofLess.putIfAbsent(element, "@WhenTrue");
                }
            }
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(WhenFalse.class)) {
            if (extractWhenFalseOf(element.getAnnotation(WhenFalse.class)) == null) {
                ofLess.putIfAbsent(element, "@WhenFalse");
            }
        }
        for (Element element : roundEnv.getElementsAnnotatedWith(WhenFalses.class)) {
            for (WhenFalse annotation : element.getAnnotation(WhenFalses.class).value()) {
                if (extractWhenFalseOf(annotation) == null) {
                    ofLess.putIfAbsent(element, "@WhenFalse");
                }
            }
        }
        ofLess.forEach((element, annotationName) -> {
            TypeElement candidate = asContributingClass(element);
            if (candidate != null && resolveSugarTarget(null, candidate) == null) {
                reportMissingFeatureTarget(element, annotationName);
            }
        });
    }

    private void reportMissingFeatureTarget(Element element, String annotationName) {
        if (isRejected(element)) {
            return;
        }
        String featureName = "<Feature>";
        if (element instanceof TypeElement typeElement) {
            TypeElement onlyFeature = resolveSugarTarget(null, typeElement);
            if (onlyFeature != null) {
                featureName = onlyFeature.getSimpleName().toString();
            }
        }
        processingEnv.getMessager().printMessage(
                Diagnostic.Kind.ERROR,
                annotationName + " on " + element.getSimpleName() + " must name its feature: add of = "
                        + featureName + ".class. Without it the annotation is ignored and the class"
                        + " never dispatches.",
                element);
    }

    /**
     * Returns why a generated {@code X::new} could not construct this element, or null
     * when it can.
     */
    private String constructionProblem(Element element) {
        ElementKind kind = element.getKind();
        if (kind != ElementKind.CLASS && kind != ElementKind.RECORD) {
            return "must be a class or record, not " + kind.name().toLowerCase().replace('_', ' ');
        }
        for (Element current = element; current instanceof TypeElement; current = current.getEnclosingElement()) {
            if (current.getModifiers().contains(Modifier.PRIVATE)) {
                return "must not be private, nor nested in a private class";
            }
        }
        if (kind == ElementKind.CLASS
                && element.getEnclosingElement() instanceof TypeElement
                && !element.getModifiers().contains(Modifier.STATIC)) {
            return "must be static: an inner class needs an enclosing instance";
        }
        if (element.getModifiers().contains(Modifier.ABSTRACT)) {
            return "must not be abstract";
        }
        ExecutableElement noArgConstructor = ElementFilter
                .constructorsIn(element.getEnclosedElements()).stream()
                .filter(constructor -> constructor.getParameters().isEmpty()
                        && !constructor.getModifiers().contains(Modifier.PRIVATE))
                .findFirst()
                .orElse(null);
        if (noArgConstructor == null) {
            return "must have a non-private no-arg constructor";
        }
        // A Supplier's get() declares no checked exception, so X::new cannot bind to a
        // constructor that declares one.
        for (TypeMirror thrown : noArgConstructor.getThrownTypes()) {
            if (validator.isChecked(thrown)) {
                return "must not declare the checked exception " + thrown + " on its no-arg"
                        + " constructor (catch it there, or wrap it in an unchecked exception)";
            }
        }
        return null;
    }

    /**
     * Validates one feature against every variant seen so far and generates its proxy and
     * metadata.
     *
     * @param earlyProxy whether its map-based proxy was already written, so only the
     *                   metadata is generated now
     */
    private void processFeatureElement(TypeElement featureElement, AnnotatedElements annotated,
                                       boolean earlyProxy) {
        Feature featureAnnotation = featureElement.getAnnotation(Feature.class);

        // The generated proxy and metadata live in the feature's package and name the
        // interface there, so a private interface, or one inside a private class, would only
        // surface as javac errors inside every generated file.
        if (privateOrInPrivateClass(featureElement)) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "@Feature " + featureElement.getSimpleName() + " must not be private, nor nested"
                            + " in a private class: FlagZen generates its proxy and metadata as"
                            + " separate classes in package " + getPackageName(featureElement)
                            + ", which must be able to name the interface.",
                    featureElement
            );
            return;
        }

        String packageName = getPackageName(featureElement);
        String interfaceName = featureElement.getSimpleName().toString();
        String flagKey = featureAnnotation.value();
        FallbackStrategy fallbackStrategy = featureAnnotation.fallback();
        FeatureType featureType = featureAnnotation.type();

        // A type parameter of the feature cannot be carried by the generated proxy and
        // metadata: they are keyed by the raw interface, and a variant implementing
        // F<String> is not a supplier of F<T>.
        if (!featureElement.getTypeParameters().isEmpty()) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "@Feature interfaces cannot declare type parameters: " + interfaceName
                            + " declares " + featureElement.getTypeParameters()
                            + ". Move the type parameter to the methods that need it.",
                    featureElement
            );
            return;
        }

        List<MethodModel> methods = MethodModel.collect(featureElement,
                processingEnv.getElementUtils(), processingEnv.getTypeUtils());

        List<VariantModel> variants = collectVariants(annotated, featureElement, featureType);
        if (validator.hasDuplicateVariantValues(variants, flagKey, featureElement)) {
            return;
        }
        if (featureType == FeatureType.DOUBLE && validator.hasOverlappingCloseToRanges(variants, featureElement)) {
            return;
        }
        String defaultVariantClassName = findDefaultVariant(annotated, featureElement);
        if (defaultVariantClassName != null && defaultInaccessibleToMetadata(defaultVariantClassName, featureElement)) {
            return;
        }

        List<String> variantEnumValues = collectVariantEnumValues(featureElement);
        if (!variantEnumValues.isEmpty() && featureType != FeatureType.STRING) {
            // A Variant enum names STRING values. A typed feature's variants are keyed by
            // their typed value, which no constant can equal, so the enum could only ever
            // decide REQUIRED coverage wrongly -- and the startup check, which judges typed
            // features by no declared values, could never back it up.
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "WHAT: feature \"" + flagKey + "\" (" + interfaceName + ") is typed " + featureType
                            + " but declares a nested Variant enum. "
                            + "WHY: a Variant enum names STRING variant values, while a " + featureType
                            + " feature's variants are keyed by their typed value, so no enum constant can"
                            + " ever match one. "
                            + "HOW: remove the Variant enum, or make the feature STRING-typed if its"
                            + " variants are named values.",
                    featureElement
            );
            return;
        }
        if (!variantEnumValues.isEmpty()) {
            validator.validateVariantValuesAgainstEnum(variants, variantEnumValues, interfaceName);
        }

        if (validator.hasDuplicateOrderValues(variants, flagKey, featureElement)) {
            return;
        }
        if (validator.hasUnorderedVariantAmongMixedDispatch(variants, flagKey)) {
            return;
        }

        boolean hasConditions = variants.stream().anyMatch(v -> v.condition() != null);
        if (fallbackStrategy == FallbackStrategy.REQUIRED
                && hasConditions
                && defaultVariantClassName == null) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Feature \"" + flagKey + "\" uses REQUIRED fallback with condition-based variants "
                            + "but has no @DefaultVariant. Add a @DefaultVariant to ensure a fallback "
                            + "when no condition matches.",
                    featureElement
            );
            return;
        }

        // The author's declaration that this feature's variants arrive from other modules.
        // Read off THIS interface, so a sibling in the same compilation that declares
        // nothing keeps its own compile-time totality (ADR-032).
        boolean crossModuleDeclared = validator.crossModuleVariantsDeclared(featureElement);

        if (fallbackStrategy == FallbackStrategy.REQUIRED
                && !variantEnumValues.isEmpty()
                && defaultVariantClassName == null) {
            // Declared cross-module: warn AND FALL THROUGH into generateCode. A
            // warn-then-return would leave the module with no metadata and no service
            // entry, so the feature would be invisible to startup discovery and the
            // deferred completeness check could never run -- the author would have traded
            // a loud compile error for a feature that silently does not exist.
            if (crossModuleDeclared) {
                validator.warnDeferredVariantCoverage(variants, variantEnumValues, flagKey,
                        interfaceName, featureElement);
            } else if (validator.hasIncompleteVariantCoverage(
                    variants, variantEnumValues, flagKey, featureElement)) {
                return;
            }
        }

        if (fallbackStrategy != FallbackStrategy.REQUIRED
                && !variantEnumValues.isEmpty()
                && defaultVariantClassName == null) {
            validator.warnUnimplementedVariants(variants, variantEnumValues, interfaceName, featureElement);
        }

        // NOT downgraded by the cross-module declaration, deliberately. A BOOLEAN feature's
        // coverage is over true/false rather than over a Variant enum, so its metadata
        // reports no declared values and the startup completeness report skips it. There is
        // no startup backstop to defer this check to, and a downgrade would drop the
        // REQUIRED guarantee outright instead of moving it (ADR-032).
        if (fallbackStrategy == FallbackStrategy.REQUIRED
                && featureType == FeatureType.BOOLEAN
                && defaultVariantClassName == null) {
            if (validator.hasIncompleteBooleanCoverage(variants, flagKey, featureElement)) {
                return;
            }
        }

        FeatureModel model = new FeatureModel(
                packageName, nameInPackage(featureElement), flagKey,
                fallbackStrategy, featureType, methods, variants, defaultVariantClassName,
                variantEnumValues, crossModuleDeclared
        );

        if (model.hasOrderedDispatch() && hasVariantInaccessibleToOrderedProxy(model)) {
            return;
        }

        if (proxyNameClaimedByAnotherFeature(model, featureElement)) {
            return;
        }

        if (earlyProxy && model.hasOrderedDispatch()) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Feature \"" + flagKey + "\" (" + interfaceName + ") gained a variant with order or a"
                            + " condition in a later annotation-processing round, after its value-dispatched"
                            + " proxy was generated: no variant was known in the round the feature appeared."
                            + " Declare one of the feature's ordered variants, or its @DefaultVariant, in the"
                            + " same round as the feature.",
                    featureElement);
            return;
        }

        generateCode(model, featureElement, !earlyProxy);
    }

    /**
     * Records which feature owns a generated proxy name, and reports an ERROR when another
     * feature already owns it.
     *
     * <p>A top-level interface keeps its name verbatim while a nested one is flattened, so a
     * top-level {@code Outer_Checkout} and a nested {@code Outer.Checkout} in one package
     * meet on one name. The naming scheme stays as it is; without this check the author met
     * a {@code FilerException} about a generated file instead of the two types involved.
     *
     * @return true when the name is already owned by a different feature
     */
    private boolean proxyNameClaimedByAnotherFeature(FeatureModel model, TypeElement featureElement) {
        String proxyName = model.packageName().isEmpty()
                ? model.proxyClassName() : model.packageName() + "." + model.proxyClassName();
        String feature = featureElement.getQualifiedName().toString();
        String owner = proxyNameOwners.putIfAbsent(proxyName, feature);
        if (owner == null || owner.equals(feature)) {
            return false;
        }
        List<String> both = new ArrayList<>(List.of(owner, feature));
        both.sort(null);
        processingEnv.getMessager().printMessage(
                Diagnostic.Kind.ERROR,
                "WHAT: features " + both.get(0) + " and " + both.get(1) + " both map to the generated"
                        + " class " + proxyName + ". "
                        + "WHY: a top-level interface keeps its name and a nested one is joined to its"
                        + " enclosing types with '_', so the two names meet and only one proxy can exist. "
                        + "HOW: rename one of the two interfaces.",
                featureElement);
        return true;
    }

    /**
     * Reports an ERROR on every variant of an ordered feature that the feature's own
     * package cannot reference.
     *
     * <p>A value-dispatched feature can leave such a variant to the contribution generated
     * in the variant's own package. An ordered proxy cannot: it constructs its variants
     * directly and never reads the merged variant map, so the reference has to compile in
     * the feature's package or the variant can never be served.
     *
     * @return true when an error was reported
     */
    private boolean hasVariantInaccessibleToOrderedProxy(FeatureModel model) {
        VariantAccessibility accessibility = new VariantAccessibility(
                processingEnv.getElementUtils(), model.packageName());
        Set<String> reported = new LinkedHashSet<>();
        for (VariantModel variant : model.variants()) {
            String className = variant.qualifiedClassName();
            if (accessibility.referenceableFromFeaturePackage(className) || !reported.add(className)) {
                continue;
            }
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Variant " + className + " of feature \"" + model.flagKey() + "\" must be accessible"
                            + " from the feature's package " + model.packageName() + ": a variant of a"
                            + " condition- or order-based feature is constructed directly by the"
                            + " feature's generated proxy. Make the class, every class enclosing it and its"
                            + " no-arg constructor public, or move it into package " + model.packageName() + ".",
                    processingEnv.getElementUtils().getTypeElement(className));
        }
        return !reported.isEmpty();
    }

    private void generateCode(FeatureModel model, TypeElement featureElement, boolean withProxy) {
        try {
            ClassNames classNames = new ClassNames(processingEnv.getElementUtils());
            if (withProxy) {
                proxyGenerator.generateProxy(model, classNames)
                        .writeTo(processingEnv.getFiler());
            }
            // Effective accessibility is built HERE, where the processing environment holds
            // the variant types and their modifiers, and handed to the generator as an
            // input. No generator re-derives the rule.
            VariantAccessibility accessibility = new VariantAccessibility(
                    processingEnv.getElementUtils(), model.packageName());
            metadataGenerator.generateMetadata(model, accessibility, classNames)
                    .writeTo(processingEnv.getFiler());
            metadataClassNames.add(model.qualifiedMetadataClassName());
        } catch (IOException e) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Failed to generate proxy: " + e.getMessage(),
                    featureElement
            );
        }
    }

    private void writeServiceFile() {
        if (metadataClassNames.isEmpty()) {
            return;
        }
        try {
            FileObject serviceFile = processingEnv.getFiler().createResource(
                    StandardLocation.CLASS_OUTPUT,
                    "",
                    "META-INF/services/com.flagzen.spi.FeatureMetadata"
            );
            try (Writer writer = serviceFile.openWriter()) {
                for (String className : metadataClassNames) {
                    writer.write(className);
                    writer.write("\n");
                }
            }
        } catch (IOException e) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.WARNING,
                    "Failed to write service file: " + e.getMessage()
            );
        }
    }

    /**
     * Writes the contribution service file beside the metadata one.
     *
     * <p>An aggregating output: it names every contribution generated across all rounds,
     * which is why this processor must stay non-incremental. A Gradle incremental marker
     * would leave a deleted variant's entry behind in this file.
     */
    private void writeContributionServiceFile() {
        if (contributionClassNames.isEmpty()) {
            return;
        }
        try {
            FileObject serviceFile = processingEnv.getFiler().createResource(
                    StandardLocation.CLASS_OUTPUT,
                    "",
                    "META-INF/services/com.flagzen.spi.VariantContribution"
            );
            try (Writer writer = serviceFile.openWriter()) {
                for (String className : contributionClassNames) {
                    writer.write(className);
                    writer.write("\n");
                }
            }
        } catch (IOException e) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.WARNING,
                    "Failed to write variant contribution service file: " + e.getMessage()
            );
        }
    }

    /**
     * One {@code @DefaultVariant} element resolved to the pair it declares: the default
     * class and the feature interface it names.
     *
     * @param defaultElement the annotated class
     * @param featureElement the feature interface it names
     */
    private record DefaultVariantPair(TypeElement defaultElement, TypeElement featureElement) {
    }

    /**
     * Resolves every {@code @DefaultVariant} in this round to its (default class, target
     * feature) pair.
     *
     * <p>Does NOT require the target feature to be in the current round: {@code @Feature}
     * has CLASS retention, so a target read off a dependency's jar resolves exactly as one
     * compiled here. That is what makes a default contributed from another module visible
     * to this processor at all; before, such an element was silently dropped.
     *
     * <p>Reports nothing, and keeps the iteration order of the annotated elements, so the
     * local feature pass reading this list sees exactly the elements and the order it saw
     * before. Skips an element whose {@code of} names nothing. One whose {@code of} names a
     * type that is not a feature is skipped too, and reported only when
     * {@code reportNonFeatureTargets} is set, so the two passes that resolve pairs report it
     * once between them.
     *
     * @param annotated the annotated elements to resolve: one round's, or every round's
     * @return the resolved pairs, in annotated-element order
     */
    private List<DefaultVariantPair> resolveDefaultVariantPairs(AnnotatedElements annotated,
                                                                 boolean reportNonFeatureTargets) {
        List<DefaultVariantPair> pairs = new ArrayList<>();
        for (Element element : annotated.annotatedWith(DefaultVariant.class)) {
            if (isRejected(element)) {
                continue;
            }
            TypeMirror targetFeature = extractDefaultVariantOf(element.getAnnotation(DefaultVariant.class));
            if (targetFeature == null) {
                continue;
            }
            Element target = processingEnv.getTypeUtils().asElement(targetFeature);
            if (!(target instanceof TypeElement featureElement)
                    || featureElement.getAnnotation(Feature.class) == null) {
                if (reportNonFeatureTargets) {
                    reportDefaultTargetIsNotAFeature(element, target);
                }
                continue;
            }
            if (!(element instanceof TypeElement defaultElement) || privateOrInPrivateClass(featureElement)) {
                continue;
            }
            pairs.add(new DefaultVariantPair(defaultElement, featureElement));
        }
        return pairs;
    }

    /**
     * Emits one {@code DefaultVariantContribution} per ({@code @DefaultVariant} class,
     * target feature) pair in this round, in the DEFAULT class's own package.
     *
     * <p>Additive and branch-free, exactly as {@link #processContributions}: it keys off
     * the {@code @DefaultVariant} elements, never off the {@code @Feature} elements, which
     * is why it fires in a module containing no feature source at all. A same-module
     * default is emitted identically and deduplicates against the feature's own
     * {@code defaultVariantClassName()} at startup by class name.
     *
     * @param roundEnv             the current round
     * @param featuresCompiledHere qualified names of the features whose own source is in
     *                             this round
     */
    private void processDefaultContributions(RoundEnvironment roundEnv, Set<String> featuresCompiledHere) {
        Map<String, ContributionGenerator.DefaultContributionModel> models = new LinkedHashMap<>();
        for (DefaultVariantPair pair : resolveDefaultVariantPairs(roundEnv::getElementsAnnotatedWith, true)) {
            TypeElement defaultElement = pair.defaultElement();
            TypeElement featureElement = pair.featureElement();
            if (!implementsInterface(defaultElement, featureElement)) {
                // Reported here ONLY when the feature was not compiled in this round: the
                // feature pass makes the same report otherwise, and making it twice would
                // read as two defects. Reported on the @DefaultVariant element, so a wrong
                // default class can never surface as a javac error inside generated code.
                if (!featuresCompiledHere.contains(featureElement.getQualifiedName().toString())) {
                    reportDefaultVariantMustImplement(defaultElement, featureElement);
                }
                continue;
            }
            ContributionGenerator.DefaultContributionModel model =
                    new ContributionGenerator.DefaultContributionModel(
                            getPackageName(defaultElement),
                            defaultElement.getQualifiedName().toString(),
                            nameInPackage(defaultElement),
                            getPackageName(featureElement),
                            nameInPackage(featureElement));
            if (claimedByAnotherPair(model.qualifiedContributionClassName(), model.defaultQualifiedName(),
                    model.featureQualifiedName(), defaultElement)) {
                continue;
            }
            // The pair is the generation unit, keyed by the class it would emit, so one
            // class naming one feature twice cannot emit the same file twice.
            models.putIfAbsent(model.qualifiedContributionClassName(), model);
        }
        models.values().forEach(this::generateDefaultContribution);
    }

    private void generateDefaultContribution(ContributionGenerator.DefaultContributionModel model) {
        try {
            contributionGenerator.generateDefaultContribution(model).writeTo(processingEnv.getFiler());
            defaultContributionClassNames.add(model.qualifiedContributionClassName());
            contributionWrittenThisRound = true;
        } catch (IOException e) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Failed to generate default variant contribution for "
                            + model.defaultQualifiedName() + ": " + e.getMessage());
        }
    }

    /**
     * A default naming a type that is not a {@code @Feature} has no default slot to fill,
     * so it would compile and never dispatch. Reported once, here, because no other pass
     * resolves such a pair.
     */
    private void reportDefaultTargetIsNotAFeature(Element defaultElement, Element target) {
        String targetName = target == null ? "the named type" : target.getSimpleName().toString();
        processingEnv.getMessager().printMessage(
                Diagnostic.Kind.ERROR,
                "@DefaultVariant on " + defaultElement.getSimpleName() + " names " + targetName
                        + ", but " + targetName + " is not a @Feature interface, so this default"
                        + " would never be used. Name the @Feature-annotated interface in 'of'.",
                defaultElement
        );
    }

    private void reportDefaultVariantMustImplement(TypeElement defaultElement, TypeElement featureElement) {
        processingEnv.getMessager().printMessage(
                Diagnostic.Kind.ERROR,
                "Default variant class " + defaultElement.getSimpleName()
                        + " must implement the feature interface "
                        + featureElement.getSimpleName(),
                defaultElement
        );
    }

    /**
     * Writes the default-contribution service file beside the variant one.
     *
     * <p>An aggregating output for the same reason {@link #writeContributionServiceFile()}
     * is: it names every default contribution generated across all rounds, so this
     * processor must stay non-incremental or a deleted default's entry would be left
     * behind.
     */
    private void writeDefaultContributionServiceFile() {
        if (defaultContributionClassNames.isEmpty()) {
            return;
        }
        try {
            FileObject serviceFile = processingEnv.getFiler().createResource(
                    StandardLocation.CLASS_OUTPUT,
                    "",
                    "META-INF/services/com.flagzen.spi.DefaultVariantContribution"
            );
            try (Writer writer = serviceFile.openWriter()) {
                for (String className : defaultContributionClassNames) {
                    writer.write(className);
                    writer.write("\n");
                }
            }
        } catch (IOException e) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.WARNING,
                    "Failed to write default variant contribution service file: " + e.getMessage()
            );
        }
    }

    private String findDefaultVariant(AnnotatedElements annotated, TypeElement featureElement) {
        for (DefaultVariantPair pair : resolveDefaultVariantPairs(annotated, false)) {
            if (!pair.featureElement().equals(featureElement)) {
                continue;
            }
            TypeElement defaultElement = pair.defaultElement();
            if (!implementsInterface(defaultElement, featureElement)) {
                reportDefaultVariantMustImplement(defaultElement, featureElement);
                continue;
            }
            return defaultElement.getQualifiedName().toString();
        }
        return null;
    }

    /**
     * Reports an ERROR when the feature's own package cannot reference its
     * {@code @DefaultVariant}: the generated metadata constructs the default as
     * {@code X::new} there, so a package-private default in another package of the module
     * would otherwise fail as a javac error inside generated code.
     *
     * @return true when an error was reported
     */
    private boolean defaultInaccessibleToMetadata(String defaultName, TypeElement featureElement) {
        String featurePackage = getPackageName(featureElement);
        if (new VariantAccessibility(processingEnv.getElementUtils(), featurePackage)
                .referenceableFromFeaturePackage(defaultName)) {
            return false;
        }
        processingEnv.getMessager().printMessage(
                Diagnostic.Kind.ERROR,
                "Default variant " + defaultName + " of feature \""
                        + featureElement.getAnnotation(Feature.class).value()
                        + "\" must be accessible from the feature's package " + featurePackage
                        + ": the feature's generated metadata constructs it. Make the class, every"
                        + " class enclosing it and its no-arg constructor public, or move it into"
                        + " package " + featurePackage + ".",
                processingEnv.getElementUtils().getTypeElement(defaultName));
        return true;
    }

    private TypeMirror extractDefaultVariantOf(DefaultVariant annotation) {
        try {
            annotation.of();
            return null;
        } catch (MirroredTypeException e) {
            TypeMirror mirror = e.getTypeMirror();
            if (mirror.toString().equals("void")) {
                return null;
            }
            return mirror;
        }
    }

    private List<VariantModel> collectVariants(AnnotatedElements annotated, TypeElement featureElement,
                                                FeatureType featureType) {
        List<VariantModel> variants = new ArrayList<>();

        for (Element element : annotated.annotatedWith(Variant.class)) {
            processVariantAnnotation(element, element.getAnnotation(Variant.class), featureElement,
                    featureType, variants);
        }

        for (Element element : annotated.annotatedWith(Variants.class)) {
            Variants container = element.getAnnotation(Variants.class);
            for (Variant variantAnnotation : container.value()) {
                processVariantAnnotation(element, variantAnnotation, featureElement,
                        featureType, variants);
            }
        }

        collectWhenTrueVariants(annotated, featureElement, variants);
        collectWhenFalseVariants(annotated, featureElement, variants);

        return variants;
    }

    private void collectWhenTrueVariants(AnnotatedElements annotated, TypeElement featureElement,
                                          List<VariantModel> variants) {
        for (Element element : annotated.annotatedWith(WhenTrue.class)) {
            processBooleanVariant(element, extractWhenTrueOf(element.getAnnotation(WhenTrue.class)), true,
                    featureElement, variants);
        }
        for (Element element : annotated.annotatedWith(WhenTrues.class)) {
            for (WhenTrue annotation : element.getAnnotation(WhenTrues.class).value()) {
                processBooleanVariant(element, extractWhenTrueOf(annotation), true, featureElement, variants);
            }
        }
    }

    private void collectWhenFalseVariants(AnnotatedElements annotated, TypeElement featureElement,
                                           List<VariantModel> variants) {
        for (Element element : annotated.annotatedWith(WhenFalse.class)) {
            processBooleanVariant(element, extractWhenFalseOf(element.getAnnotation(WhenFalse.class)), false,
                    featureElement, variants);
        }
        for (Element element : annotated.annotatedWith(WhenFalses.class)) {
            for (WhenFalse annotation : element.getAnnotation(WhenFalses.class).value()) {
                processBooleanVariant(element, extractWhenFalseOf(annotation), false, featureElement, variants);
            }
        }
    }

    /**
     * Adds one sugar annotation's variant when it targets {@code featureElement}. The target
     * is resolved by {@link #resolveSugarTarget}, the routine the contribution pass uses as
     * well, so the two passes cannot infer different targets for one annotation.
     */
    private void processBooleanVariant(Element element, TypeMirror declaredTarget, boolean booleanValue,
                                        TypeElement featureElement, List<VariantModel> variants) {
        TypeElement candidate = asContributingClass(element);
        if (candidate == null || isRejected(element)) {
            return;
        }
        TypeElement targetElement = resolveSugarTarget(declaredTarget, candidate);
        if (targetElement == null || !targetElement.equals(featureElement)) {
            return;
        }
        TypeElement variantElement = (TypeElement) element;
        if (!implementsInterface(variantElement, featureElement)) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Variant class " + variantElement.getSimpleName()
                            + " must implement the feature interface "
                            + featureElement.getSimpleName(),
                    variantElement
            );
            return;
        }
        if (isSugarOnNonBooleanFeature(variantElement, featureElement, booleanValue)) {
            return;
        }
        variants.add(VariantModel.ofBoolean(variantElement.getQualifiedName().toString(), booleanValue));
    }

    /**
     * Reports an ERROR when a {@code @WhenTrue} or {@code @WhenFalse} variant targets a
     * feature that is not BOOLEAN. The sugar binds the variant to {@code "true"} or
     * {@code "false"}: an INT feature's proxy would fail to parse that key at runtime, and
     * a STRING feature would silently dispatch the variant on the literal text.
     *
     * @return true when an error was reported
     */
    private boolean isSugarOnNonBooleanFeature(TypeElement variantElement, TypeElement featureElement,
                                               boolean booleanValue) {
        Feature feature = featureElement.getAnnotation(Feature.class);
        if (feature.type() == FeatureType.BOOLEAN) {
            return false;
        }
        String name = booleanValue ? "@WhenTrue" : "@WhenFalse";
        processingEnv.getMessager().printMessage(
                Diagnostic.Kind.ERROR,
                name + " on " + variantElement.getSimpleName() + " targets feature \"" + feature.value()
                        + "\", which is " + feature.type() + "; " + name + " applies only to a BOOLEAN"
                        + " feature. Use @Variant with the value attribute for " + feature.type()
                        + ", or declare the feature type = FeatureType.BOOLEAN.",
                variantElement);
        return true;
    }

    private TypeMirror extractWhenTrueOf(WhenTrue annotation) {
        try {
            annotation.of();
            return null;
        } catch (MirroredTypeException e) {
            TypeMirror mirror = e.getTypeMirror();
            if (mirror.toString().equals("void")) {
                return null;
            }
            return mirror;
        }
    }

    private TypeMirror extractWhenFalseOf(WhenFalse annotation) {
        try {
            annotation.of();
            return null;
        } catch (MirroredTypeException e) {
            TypeMirror mirror = e.getTypeMirror();
            if (mirror.toString().equals("void")) {
                return null;
            }
            return mirror;
        }
    }

    private void processVariantAnnotation(Element element, Variant variantAnnotation,
                                          TypeElement featureElement, FeatureType featureType,
                                          List<VariantModel> variants) {
        if (isRejected(element)) {
            return;
        }
        TypeMirror targetFeature = extractVariantOf(variantAnnotation);
        if (targetFeature == null) {
            return;
        }
        TypeElement targetElement = (TypeElement) processingEnv.getTypeUtils()
                .asElement(targetFeature);
        if (targetElement == null || !targetElement.equals(featureElement)) {
            return;
        }
        TypeElement variantElement = (TypeElement) element;
        if (!implementsInterface(variantElement, featureElement)) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "Variant class " + variantElement.getSimpleName()
                            + " must implement the feature interface "
                            + featureElement.getSimpleName(),
                    variantElement
            );
            return;
        }

        String qualifiedName = variantElement.getQualifiedName().toString();
        String variantSimpleName = variantElement.getSimpleName().toString();
        Feature featureAnnotation = featureElement.getAnnotation(Feature.class);
        String flagKey = featureAnnotation.value();

        if (validator.hasTypeMismatch(variantAnnotation, featureType, variantSimpleName, flagKey, variantElement)) {
            return;
        }
        if (validator.hasInvalidCloseTo(variantAnnotation, featureType, variantSimpleName, variantElement)) {
            return;
        }

        ConditionModel conditionModel = extractConditionModel(variantAnnotation, featureType, variantElement,
                getPackageName(featureElement), true);
        int order = variantAnnotation.order();

        // Condition-only variant: no value, just a predicate -- and therefore no variant key
        if (conditionModel != null && !hasTypedValue(variantAnnotation)) {
            variants.add(VariantModel.conditionOnly(qualifiedName, featureType, conditionModel, order));
            return;
        }

        List<VariantModel> valueVariants = buildValueVariantModels(variantAnnotation, featureType,
                qualifiedName, conditionModel, order);
        if (valueVariants == null) {
            processingEnv.getMessager().printMessage(
                    Diagnostic.Kind.ERROR,
                    "@Variant on " + variantSimpleName + ": empty variant values are not permitted",
                    variantElement
            );
            return;
        }
        variants.addAll(valueVariants);
    }

    /**
     * Builds the value-carrying variant models for one {@code @Variant} annotation.
     *
     * <p>Sole owner of the per-type key construction, so the feature pass and the
     * cross-module contribution pass cannot derive two different canonical key forms
     * for the same annotation. Reports nothing: the caller owns the diagnostic, which is
     * why an empty string value is signalled by a null return rather than a message.
     *
     * @return the models, or null when a declared string value is empty
     */
    private List<VariantModel> buildValueVariantModels(Variant variantAnnotation, FeatureType featureType,
                                                       String qualifiedName, ConditionModel conditionModel,
                                                       int order) {
        List<VariantModel> models = new ArrayList<>();
        if (featureType == FeatureType.INT) {
            for (int intVal : variantAnnotation.intValue()) {
                models.add(new VariantModel(qualifiedName, "", intVal, Long.MIN_VALUE,
                        Double.NaN, 0.0, false, featureType, conditionModel, order));
            }
            return models;
        }
        if (featureType == FeatureType.LONG) {
            for (long longVal : variantAnnotation.longValue()) {
                models.add(new VariantModel(qualifiedName, "", Integer.MIN_VALUE, longVal,
                        Double.NaN, 0.0, false, FeatureType.LONG, conditionModel, order));
            }
            return models;
        }
        if (featureType == FeatureType.DOUBLE) {
            for (CloseTo closeTo : variantAnnotation.doubleValue()) {
                models.add(new VariantModel(qualifiedName, "", Integer.MIN_VALUE, Long.MIN_VALUE,
                        closeTo.value(), closeTo.delta(), false, FeatureType.DOUBLE, conditionModel, order));
            }
            return models;
        }
        if (featureType == FeatureType.BOOLEAN) {
            for (boolean booleanValue : variantAnnotation.booleanValue()) {
                models.add(new VariantModel(qualifiedName, "", Integer.MIN_VALUE, Long.MIN_VALUE,
                        Double.NaN, 0.0, booleanValue, FeatureType.BOOLEAN, conditionModel, order));
            }
            return models;
        }
        for (String stringValue : variantAnnotation.value()) {
            if (stringValue.isEmpty()) {
                return null;
            }
            models.add(new VariantModel(qualifiedName, stringValue, conditionModel, order));
        }
        return models;
    }

    /**
     * Reads a {@code @Variant}'s condition, or returns null when it declares none or declares
     * a malformed one.
     *
     * @param featurePackage the package of the proxy that will construct the predicate, so
     *                       its accessibility is checked from there; null when no proxy of this
     *                       compilation will
     * @param report         whether to report a malformed condition; false when another pass
     *                       reports the same annotation
     */
    private ConditionModel extractConditionModel(Variant variantAnnotation,
                                                   FeatureType featureType,
                                                   Element variantElement,
                                                   String featurePackage,
                                                   boolean report) {
        Condition condition = variantAnnotation.when();

        TypeMirror matchesMirror = extractConditionMatches(condition);
        TypeMirror notMatchesMirror = extractConditionNotMatches(condition);

        boolean hasMatches = matchesMirror != null
                && !matchesMirror.toString().equals(Condition.Sentinel.class.getCanonicalName());
        boolean hasNotMatches = notMatchesMirror != null
                && !notMatchesMirror.toString().equals(Condition.Sentinel.class.getCanonicalName());

        if (hasMatches && hasNotMatches) {
            if (report) {
                processingEnv.getMessager().printMessage(
                        Diagnostic.Kind.ERROR,
                        "@Condition: matches and notMatches are mutually exclusive. "
                                + "Use only one on each @Condition.",
                        variantElement
                );
            }
            return null;
        }

        TypeMirror predicateMirror = hasMatches ? matchesMirror : hasNotMatches ? notMatchesMirror : null;
        if (predicateMirror != null) {
            String problem = validator.predicateProblem(predicateMirror, featureType, featurePackage);
            if (problem != null) {
                if (report) {
                    processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, problem, variantElement);
                }
                return null;
            }
        }

        if (hasMatches) {
            return new ConditionModel(matchesMirror.toString(), false);
        }
        if (hasNotMatches) {
            return new ConditionModel(notMatchesMirror.toString(), true);
        }
        return null;
    }

    private TypeMirror extractConditionMatches(Condition condition) {
        try {
            condition.matches();
            return null;
        } catch (MirroredTypeException e) {
            return e.getTypeMirror();
        }
    }

    private TypeMirror extractConditionNotMatches(Condition condition) {
        try {
            condition.notMatches();
            return null;
        } catch (MirroredTypeException e) {
            return e.getTypeMirror();
        }
    }

    private boolean hasTypedValue(Variant annotation) {
        return annotation.value().length > 0
                || annotation.intValue().length > 0
                || annotation.longValue().length > 0
                || annotation.doubleValue().length > 0
                || annotation.booleanValue().length > 0;
    }

    private boolean implementsInterface(TypeElement variantElement, TypeElement featureElement) {
        TypeMirror featureType = featureElement.asType();
        for (TypeMirror implementedInterface : variantElement.getInterfaces()) {
            if (processingEnv.getTypeUtils().isSameType(
                    processingEnv.getTypeUtils().erasure(implementedInterface),
                    processingEnv.getTypeUtils().erasure(featureType))) {
                return true;
            }
        }
        return false;
    }

    private TypeMirror extractVariantOf(Variant annotation) {
        try {
            annotation.of();
            return null; // default void.class
        } catch (MirroredTypeException e) {
            TypeMirror mirror = e.getTypeMirror();
            if (mirror.toString().equals("void")) {
                return null;
            }
            return mirror;
        }
    }

    private List<String> collectVariantEnumValues(TypeElement featureElement) {
        List<String> values = new ArrayList<>();
        for (Element enclosed : featureElement.getEnclosedElements()) {
            if (enclosed.getKind() == ElementKind.ENUM
                    && enclosed.getSimpleName().toString().equals("Variant")) {
                TypeElement enumElement = (TypeElement) enclosed;
                for (Element enumConstant : enumElement.getEnclosedElements()) {
                    if (enumConstant.getKind() == ElementKind.ENUM_CONSTANT) {
                        values.add(enumConstant.getSimpleName().toString());
                    }
                }
            }
        }
        return values;
    }

    /**
     * Returns a type's name within its package: its simple name, or for a nested type the
     * dotted chain of enclosing types ({@code Outer.Inner}).
     */
    private String nameInPackage(TypeElement element) {
        String qualifiedName = element.getQualifiedName().toString();
        String packageName = getPackageName(element);
        return packageName.isEmpty() ? qualifiedName : qualifiedName.substring(packageName.length() + 1);
    }

    private String getPackageName(TypeElement element) {
        Element enclosing = element.getEnclosingElement();
        while (enclosing != null && !(enclosing instanceof PackageElement)) {
            enclosing = enclosing.getEnclosingElement();
        }
        return enclosing != null ? ((PackageElement) enclosing).getQualifiedName().toString() : "";
    }
}
