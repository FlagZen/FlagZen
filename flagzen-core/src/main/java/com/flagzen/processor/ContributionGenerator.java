package com.flagzen.processor;

import com.flagzen.spi.DefaultVariantContribution;
import com.flagzen.spi.VariantContribution;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.ParameterizedTypeName;
import com.squareup.javapoet.TypeSpec;

import javax.lang.model.element.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Generates {Variant}_{Feature}_FlagZenContribution and
 * {Default}_{Feature}_FlagZenDefaultContribution classes using JavaPoet.
 *
 * <p>The class is emitted in the VARIANT's own package, which is what makes a
 * package-private variant reachable through a compiled {@code X::new} supplier. It is
 * emitted identically whether the feature is in the same module or another one: the
 * contribution carries no knowledge of module boundaries, so there is no
 * generation-time branch to get wrong.
 */
final class ContributionGenerator {

    /**
     * Compile-time model of one (variant class, target feature) contribution.
     *
     * @param variantPackageName package of the contributing variant class, which is also
     *                           the package the contribution is emitted into
     * @param variantQualifiedName fully qualified contributing variant class name
     * @param variantSimpleName name of the contributing variant class within its package,
     *                          dotted for a nested class
     * @param featurePackageName package of the target feature interface
     * @param featureSimpleName name of the target feature interface within its package
     * @param variants the value-carrying variant models this class declares for that feature
     * @param featureVisibleAtCompileTime whether the target feature's own source was being
     *                                    compiled in the same round as this variant, which
     *                                    is what decides whether the feature's proxy could
     *                                    have baked this variant in
     * @param conditionWithoutValue whether an annotation of this class for this feature
     *                              declares a condition or order but no value, so it carries
     *                              no supplier and is visible only through this flag
     */
    record ContributionModel(String variantPackageName, String variantQualifiedName,
                             String variantSimpleName, String featurePackageName,
                             String featureSimpleName, List<VariantModel> variants,
                             boolean featureVisibleAtCompileTime, boolean conditionWithoutValue) {

        /**
         * Returns this model with another annotation's variants for the same
         * (variant, feature) pair appended.
         *
         * @param additional the later model for the same pair
         * @return the combined model
         */
        ContributionModel withAdditionalVariants(ContributionModel additional) {
            List<VariantModel> combined = new ArrayList<>(variants);
            combined.addAll(additional.variants());
            return new ContributionModel(variantPackageName, variantQualifiedName, variantSimpleName,
                    featurePackageName, featureSimpleName, List.copyOf(combined),
                    featureVisibleAtCompileTime, conditionWithoutValue || additional.conditionWithoutValue());
        }

        /**
         * Returns true when any of this class's annotations for this feature declares a
         * dispatch order or a condition. Read from the same models the suppliers are built
         * from, so the announcement and the values it carries cannot disagree.
         */
        boolean declaresConditionOrOrder() {
            return conditionWithoutValue || variants.stream()
                    .anyMatch(variant -> variant.condition() != null
                            || variant.order() != Integer.MAX_VALUE);
        }

        /**
         * Returns the name of the generated contribution class: the contributing class's
         * name in its package, then the feature's QUALIFIED name, so one class contributing
         * to {@code a.Flags} and {@code b.Flags} generates two classes.
         */
        String contributionClassName() {
            return flat(variantSimpleName) + "_" + flat(featureQualifiedName()) + "_FlagZenContribution";
        }

        /** Returns the fully qualified name of the target feature interface. */
        String featureQualifiedName() {
            return featurePackageName.isEmpty() ? featureSimpleName : featurePackageName + "." + featureSimpleName;
        }

        /** Returns the fully qualified name of the generated contribution class. */
        String qualifiedContributionClassName() {
            return variantPackageName.isEmpty()
                    ? contributionClassName()
                    : variantPackageName + "." + contributionClassName();
        }
    }

    /**
     * Compile-time model of one ({@code @DefaultVariant} class, target feature)
     * contribution.
     *
     * <p>Carries no variant key and no condition flags: a default answers for the feature
     * when NO value claimed the flag, so there is no key it could be indexed by and no
     * order it could take part in. That is exactly why it travels on its own SPI rather
     * than on {@code VariantContribution}, whose key-indexed shape would force a
     * default-only contribution to invent one.
     *
     * @param defaultPackageName package of the contributing default class, which is also
     *                           the package the contribution is emitted into, so a
     *                           package-private default stays reachable
     * @param defaultQualifiedName fully qualified contributing default class name
     * @param defaultSimpleName name of the contributing default class within its package,
     *                          dotted for a nested class
     * @param featurePackageName package of the target feature interface
     * @param featureSimpleName name of the target feature interface within its package
     */
    record DefaultContributionModel(String defaultPackageName, String defaultQualifiedName,
                                    String defaultSimpleName, String featurePackageName,
                                    String featureSimpleName) {

        /**
         * Returns the name of the generated default contribution class, built from the
         * feature's qualified name for the same reason as the variant contribution's.
         */
        String contributionClassName() {
            return flat(defaultSimpleName) + "_" + flat(featureQualifiedName()) + "_FlagZenDefaultContribution";
        }

        /** Returns the fully qualified name of the target feature interface. */
        String featureQualifiedName() {
            return featurePackageName.isEmpty() ? featureSimpleName : featurePackageName + "." + featureSimpleName;
        }

        /** Returns the fully qualified name of the generated default contribution class. */
        String qualifiedContributionClassName() {
            return defaultPackageName.isEmpty()
                    ? contributionClassName()
                    : defaultPackageName + "." + contributionClassName();
        }
    }

    /**
     * Generates the announcement that one class is the {@code @DefaultVariant} of one
     * feature.
     *
     * <p>Emitted identically whether the feature is in the same module or another one, for
     * the same reason {@link #generateContribution} is: the contribution carries no
     * knowledge of module boundaries, so there is no generation-time branch to get wrong.
     *
     * @param model the (default class, feature) pair to announce
     * @return the generated source file
     */
    JavaFile generateDefaultContribution(DefaultContributionModel model) {
        ClassName featureType = className(model.featurePackageName(), model.featureSimpleName());
        ClassName defaultType = className(model.defaultPackageName(), model.defaultSimpleName());
        ParameterizedTypeName supplierType = ParameterizedTypeName.get(
                ClassName.get(Supplier.class), featureType);

        TypeSpec contributionClass = TypeSpec.classBuilder(model.contributionClassName())
                .addJavadoc("Generated announcement that $L is the default variant of $L.\n",
                        model.defaultSimpleName(), model.featureSimpleName())
                .addModifiers(Modifier.PUBLIC)
                .addSuperinterface(ParameterizedTypeName.get(
                        ClassName.get(DefaultVariantContribution.class), featureType))
                .addMethod(MethodSpec.constructorBuilder()
                        .addJavadoc("Required by $T.\n", java.util.ServiceLoader.class)
                        .addModifiers(Modifier.PUBLIC)
                        .build())
                .addMethod(MethodSpec.methodBuilder("featureType")
                        .addAnnotation(Override.class)
                        .addModifiers(Modifier.PUBLIC)
                        .returns(ParameterizedTypeName.get(ClassName.get(Class.class), featureType))
                        .addStatement("return $T.class", featureType)
                        .build())
                .addMethod(MethodSpec.methodBuilder("contributingClassName")
                        .addAnnotation(Override.class)
                        .addModifiers(Modifier.PUBLIC)
                        .returns(String.class)
                        .addStatement("return $S", model.defaultQualifiedName())
                        .build())
                .addMethod(MethodSpec.methodBuilder("supplier")
                        .addAnnotation(Override.class)
                        .addModifiers(Modifier.PUBLIC)
                        .returns(supplierType)
                        .addStatement("return $T::new", defaultType)
                        .build())
                .build();

        return JavaFile.builder(model.defaultPackageName(), contributionClass).build();
    }

    JavaFile generateContribution(ContributionModel model) {
        ClassName featureType = className(model.featurePackageName(), model.featureSimpleName());
        ClassName variantType = className(model.variantPackageName(), model.variantSimpleName());
        ParameterizedTypeName supplierType = ParameterizedTypeName.get(
                ClassName.get(Supplier.class), featureType);
        ParameterizedTypeName suppliersMapType = ParameterizedTypeName.get(
                ClassName.get(Map.class), ClassName.get(String.class), supplierType);

        TypeSpec contributionClass = TypeSpec.classBuilder(model.contributionClassName())
                .addJavadoc("Generated announcement that $L contributes variants of $L.\n",
                        model.variantSimpleName(), model.featureSimpleName())
                .addModifiers(Modifier.PUBLIC)
                .addSuperinterface(ParameterizedTypeName.get(
                        ClassName.get(VariantContribution.class), featureType))
                .addMethod(MethodSpec.constructorBuilder()
                        .addJavadoc("Required by $T.\n", java.util.ServiceLoader.class)
                        .addModifiers(Modifier.PUBLIC)
                        .build())
                .addMethod(MethodSpec.methodBuilder("featureType")
                        .addAnnotation(Override.class)
                        .addModifiers(Modifier.PUBLIC)
                        .returns(ParameterizedTypeName.get(ClassName.get(Class.class), featureType))
                        .addStatement("return $T.class", featureType)
                        .build())
                .addMethod(MethodSpec.methodBuilder("contributingClassName")
                        .addAnnotation(Override.class)
                        .addModifiers(Modifier.PUBLIC)
                        .returns(String.class)
                        .addStatement("return $S", model.variantQualifiedName())
                        .build())
                .addMethod(buildFlagMethod("featureVisibleAtCompileTime",
                        model.featureVisibleAtCompileTime()))
                .addMethod(buildFlagMethod("declaresConditionOrOrder",
                        model.declaresConditionOrOrder()))
                .addMethod(buildVariantSuppliersMethod(model, variantType, supplierType, suppliersMapType))
                .build();

        return JavaFile.builder(model.variantPackageName(), contributionClass).build();
    }

    /** Emits one boolean SPI method whose answer is fixed when this module is compiled. */
    private MethodSpec buildFlagMethod(String name, boolean value) {
        return MethodSpec.methodBuilder(name)
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(boolean.class)
                .addStatement("return $L", value)
                .build();
    }

    private MethodSpec buildVariantSuppliersMethod(ContributionModel model, ClassName variantType,
                                                   ParameterizedTypeName supplierType,
                                                   ParameterizedTypeName suppliersMapType) {
        // Same canonical key form the feature's own metadata uses: VariantModel owns it.
        // Sole place contributed keys are deduplicated -- the generated map literal would
        // reject a repeated key at class-initialisation time, turning a declaration
        // mistake into a runtime failure far from its cause.
        Set<String> keys = new LinkedHashSet<>();
        model.variants().forEach(variant -> keys.add(variant.variantKeyLiteral()));

        List<CodeBlock> entries = new ArrayList<>();
        for (String key : keys) {
            entries.add(CodeBlock.of("$S, ($T) $T::new", key, supplierType, variantType));
        }

        return MethodSpec.methodBuilder("variantSuppliers")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(suppliersMapType)
                .addStatement(GeneratedMaps.returnMapOf(entries))
                .build();
    }

    /**
     * Builds the class name of a type from its package and its name within that package,
     * which for a nested type is dotted ({@code Outer.Inner}). A bare simple name would
     * drop the enclosing class and generate a reference that does not compile.
     */
    static ClassName className(String packageName, String nameInPackage) {
        String[] names = nameInPackage.split("\\.");
        return ClassName.get(packageName, names[0], Arrays.copyOfRange(names, 1, names.length));
    }

    /**
     * A name within a package as one identifier: {@code Outer.Inner} becomes
     * {@code Outer_Inner}, and a {@code _} inside a name is doubled first, so
     * {@code A_B.C} ({@code A__B_C}) and {@code A.B_C} ({@code A_B__C}) stay apart.
     *
     * <p>A name without an underscore keeps the spelling it always had. The encoding is
     * not fully injective -- a segment that begins or ends with {@code _} can still meet
     * another one, and a single {@code _} also joins the variant to the feature -- so the
     * processor checks every generated name for a second, different pair and refuses it.
     */
    static String flat(String nameInPackage) {
        return nameInPackage.replace("_", "__").replace('.', '_');
    }
}
