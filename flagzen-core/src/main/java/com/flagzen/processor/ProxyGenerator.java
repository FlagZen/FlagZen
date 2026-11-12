package com.flagzen.processor;

import com.flagzen.EvaluationContext;
import com.flagzen.FallbackStrategy;
import com.flagzen.FeatureType;
import com.flagzen.FlagContext;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.DispatchOutcome;
import com.flagzen.spi.FlagProvider;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.FieldSpec;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.ParameterizedTypeName;
import com.squareup.javapoet.TypeName;
import com.squareup.javapoet.TypeSpec;

import javax.lang.model.element.Modifier;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.DoublePredicate;
import java.util.function.IntPredicate;
import java.util.function.LongPredicate;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Collectors;

/**
 * Generates {Feature}_FlagZenProxy and {Feature}_FlagZenMetadata classes using JavaPoet.
 */
final class ProxyGenerator {

    /**
     * The proxy's private resolver. {@code $}-prefixed, which Java reserves by convention for
     * generated code, so no method a feature interface declares can share its name.
     */
    private static final String RESOLVE_METHOD = "$resolveVariant";

    /**
     * The local a NOOP dispatch method holds the resolved variant in. {@code $}-prefixed
     * for the same reason, so no parameter the interface declares can shadow it.
     */
    private static final String DELEGATE_LOCAL = "$delegate";

    /**
     * The local a resolver holds the matched variant in. RESOLVED is emitted only after this
     * local is assigned, so a variant whose constructor throws emits no event.
     */
    private static final String VARIANT_LOCAL = "$variant";

    /**
     * Generates the feature's proxy.
     *
     * @param model the feature's compile-time model
     * @param classNames resolves the variant and predicate classes the proxy instantiates
     */
    JavaFile generateProxy(FeatureModel model, ClassNames classNames) {
        ClassName interfaceType = model.interfaceType();
        ClassName flagProviderType = ClassName.get(FlagProvider.class);
        ClassName supplierOfFeature = ClassName.get(Supplier.class);
        ParameterizedTypeName supplierType = ParameterizedTypeName.get(supplierOfFeature, interfaceType);

        TypeSpec.Builder proxyBuilder = TypeSpec.classBuilder(model.proxyClassName())
                .addModifiers(Modifier.PUBLIC)
                .addSuperinterface(interfaceType);

        if (model.hasOrderedDispatch()) {
            buildOrderedDispatchProxy(proxyBuilder, model, flagProviderType, supplierType, classNames);
        } else {
            buildMapBasedProxy(proxyBuilder, model, interfaceType, flagProviderType, supplierType);
        }

        // Private resolve method
        proxyBuilder.addMethod(buildResolveMethod(model, interfaceType, supplierType));

        // Interface methods with dispatch logic
        for (MethodModel method : model.methods()) {
            proxyBuilder.addMethod(buildDispatchMethod(method, interfaceType, model.fallbackStrategy()));
        }

        // toString
        proxyBuilder.addMethod(MethodSpec.methodBuilder("toString")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(String.class)
                .addStatement("return $S", "FlagZenProxy[" + model.flagKey() + "]")
                .build());

        TypeSpec proxyClass = proxyBuilder.build();
        return JavaFile.builder(model.packageName(), proxyClass).build();
    }

    private void buildMapBasedProxy(TypeSpec.Builder proxyBuilder, FeatureModel model,
                                     ClassName interfaceType, ClassName flagProviderType,
                                     ParameterizedTypeName supplierType) {
        TypeName variantKeyType = variantKeyType(model.featureType());
        ParameterizedTypeName variantsMapType = ParameterizedTypeName.get(
                ClassName.get(Map.class),
                variantKeyType,
                supplierType
        );

        // Fields
        proxyBuilder.addField(FieldSpec.builder(flagProviderType, "flagProvider", Modifier.PRIVATE, Modifier.FINAL).build());
        proxyBuilder.addField(FieldSpec.builder(variantsMapType, "variants", Modifier.PRIVATE, Modifier.FINAL).build());
        proxyBuilder.addField(FieldSpec.builder(supplierType, "defaultVariant", Modifier.PRIVATE, Modifier.FINAL).build());
        proxyBuilder.addField(FieldSpec.builder(FallbackStrategy.class, "fallbackStrategy", Modifier.PRIVATE, Modifier.FINAL).build());
        proxyBuilder.addField(FieldSpec.builder(DispatchHookNotifier.class, "notifier", Modifier.PRIVATE, Modifier.FINAL).build());

        // Package-private constructor
        proxyBuilder.addMethod(MethodSpec.constructorBuilder()
                .addParameter(flagProviderType, "flagProvider")
                .addParameter(variantsMapType, "variants")
                .addParameter(supplierType, "defaultVariant")
                .addParameter(FallbackStrategy.class, "fallbackStrategy")
                .addParameter(DispatchHookNotifier.class, "notifier")
                .addStatement("this.flagProvider = flagProvider")
                .addStatement("this.variants = variants")
                .addStatement("this.defaultVariant = defaultVariant")
                .addStatement("this.fallbackStrategy = fallbackStrategy")
                .addStatement("this.notifier = notifier")
                .build());
    }

    private void buildOrderedDispatchProxy(TypeSpec.Builder proxyBuilder, FeatureModel model,
                                            ClassName flagProviderType,
                                            ParameterizedTypeName supplierType, ClassNames classNames) {
        TypeName predicateType = predicateTypeForFeature(model.featureType());

        // Fields: flagProvider, defaultVariant, fallbackStrategy (common)
        proxyBuilder.addField(FieldSpec.builder(flagProviderType, "flagProvider", Modifier.PRIVATE, Modifier.FINAL).build());
        proxyBuilder.addField(FieldSpec.builder(supplierType, "defaultVariant", Modifier.PRIVATE, Modifier.FINAL).build());
        proxyBuilder.addField(FieldSpec.builder(FallbackStrategy.class, "fallbackStrategy", Modifier.PRIVATE, Modifier.FINAL).build());
        proxyBuilder.addField(FieldSpec.builder(DispatchHookNotifier.class, "notifier", Modifier.PRIVATE, Modifier.FINAL).build());

        // Sort variants by order for deterministic field naming and dispatch sequence
        List<VariantModel> sortedVariants = model.variants().stream()
                .sorted(Comparator.comparingInt(VariantModel::order))
                .toList();

        // Generate predicate fields and variant supplier fields
        MethodSpec.Builder ctorBuilder = MethodSpec.constructorBuilder()
                .addParameter(flagProviderType, "flagProvider")
                .addParameter(supplierType, "defaultVariant")
                .addParameter(FallbackStrategy.class, "fallbackStrategy")
                .addParameter(DispatchHookNotifier.class, "notifier")
                .addStatement("this.flagProvider = flagProvider")
                .addStatement("this.defaultVariant = defaultVariant")
                .addStatement("this.fallbackStrategy = fallbackStrategy")
                .addStatement("this.notifier = notifier");

        for (int i = 0; i < sortedVariants.size(); i++) {
            VariantModel variant = sortedVariants.get(i);

            // Variant supplier field
            String supplierFieldName = "variant" + i;
            proxyBuilder.addField(FieldSpec.builder(supplierType, supplierFieldName, Modifier.PRIVATE, Modifier.FINAL).build());
            ctorBuilder.addStatement("this.$L = ($T) $T::new",
                    supplierFieldName, supplierType,
                    classNames.of(variant.qualifiedClassName()));

            // Predicate field (only for condition-based variants)
            if (variant.condition() != null) {
                String predFieldName = "pred" + i;
                proxyBuilder.addField(FieldSpec.builder(predicateType, predFieldName, Modifier.PRIVATE, Modifier.FINAL).build());
                ctorBuilder.addStatement("this.$L = new $T()",
                        predFieldName,
                        classNames.of(variant.condition().predicateClassName()));
            }
        }

        proxyBuilder.addMethod(ctorBuilder.build());
    }

    private static TypeName predicateTypeForFeature(FeatureType featureType) {
        return switch (featureType) {
            case INT -> ClassName.get(IntPredicate.class);
            case LONG -> ClassName.get(LongPredicate.class);
            case DOUBLE -> ClassName.get(DoublePredicate.class);
            case BOOLEAN -> ParameterizedTypeName.get(
                    ClassName.get(Predicate.class), ClassName.get(Boolean.class));
            default -> ParameterizedTypeName.get(
                    ClassName.get(Predicate.class), ClassName.get(String.class));
        };
    }

    private MethodSpec buildResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        return switch (model.featureType()) {
            case INT -> buildIntResolveMethod(model, interfaceType, supplierType);
            case LONG -> buildLongResolveMethod(model, interfaceType, supplierType);
            case BOOLEAN -> buildBooleanResolveMethod(model, interfaceType, supplierType);
            case DOUBLE -> buildDoubleResolveMethod(model, interfaceType, supplierType);
            default -> buildStringResolveMethod(model, interfaceType, supplierType);
        };
    }

    private MethodSpec buildIntResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        if (model.hasOrderedDispatch()) {
            return buildOrderedIntResolveMethod(model, interfaceType);
        }
        return buildMapBasedIntResolveMethod(model, interfaceType, supplierType);
    }

    private MethodSpec buildLongResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        if (model.hasOrderedDispatch()) {
            return buildOrderedLongResolveMethod(model, interfaceType);
        }
        return buildMapBasedLongResolveMethod(model, interfaceType, supplierType);
    }

    private MethodSpec buildDoubleResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        if (model.hasOrderedDispatch()) {
            return buildOrderedDoubleResolveMethod(model, interfaceType);
        }
        return buildMapBasedDoubleResolveMethod(model, interfaceType, supplierType);
    }

    private MethodSpec buildBooleanResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        if (model.hasOrderedDispatch()) {
            return buildOrderedBooleanResolveMethod(model, interfaceType);
        }
        return buildMapBasedBooleanResolveMethod(model, interfaceType, supplierType);
    }

    private MethodSpec buildMapBasedIntResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        ClassName optionalIntType = ClassName.get("java.util", "OptionalInt");
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T flagValue = (context != null) ? flagProvider.getInt($S, context) : flagProvider.getInt($S)",
                        optionalIntType, model.flagKey(), model.flagKey());

        builder.beginControlFlow("if (flagValue.isPresent())")
                .addStatement("$T supplier = variants.get(flagValue.getAsInt())", supplierType)
                .beginControlFlow("if (supplier != null)");
        builder.addStatement("$T $L = supplier.get()", interfaceType, VARIANT_LOCAL);
        FlagValueShape.INT.addResolvedEmission(builder, model.flagKey());
        builder.addStatement("return $L", VARIANT_LOCAL)
                .endControlFlow()
                .endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.INT,
                CodeBlock.of("throw new $T($S, $T.valueOf(flagValue.getAsInt()), variants.keySet())",
                        UnmatchedVariantException.class, model.flagKey(), String.class));

        return builder.build();
    }

    private MethodSpec buildOrderedIntResolveMethod(FeatureModel model, ClassName interfaceType) {
        ClassName optionalIntType = ClassName.get("java.util", "OptionalInt");
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T flagValue = (context != null) ? flagProvider.getInt($S, context) : flagProvider.getInt($S)",
                        optionalIntType, model.flagKey(), model.flagKey());

        List<VariantModel> sortedVariants = model.variants().stream()
                .sorted(Comparator.comparingInt(VariantModel::order))
                .toList();

        builder.beginControlFlow("if (flagValue.isPresent())")
                .addStatement("int value = flagValue.getAsInt()");

        for (int i = 0; i < sortedVariants.size(); i++) {
            VariantModel variant = sortedVariants.get(i);
            String supplierFieldName = "variant" + i;

            if (variant.condition() != null) {
                String predFieldName = "pred" + i;
                if (variant.condition().negated()) {
                    builder.beginControlFlow("if (!$L.test(value))", predFieldName);
                } else {
                    builder.beginControlFlow("if ($L.test(value))", predFieldName);
                }
            } else {
                builder.beginControlFlow("if (value == $L)", variant.intVariantValue());
            }

            builder.addStatement("$T $L = $L.get()", interfaceType, VARIANT_LOCAL, supplierFieldName);

            FlagValueShape.INT.addOrderedResolvedEmission(builder, model.flagKey(), reportedVariantValue(variant));

            builder.addStatement("return $L", VARIANT_LOCAL);
            builder.endControlFlow();
        }

        builder.endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.INT,
                CodeBlock.of("throw $T.forConditionFeature($S, $T.valueOf(flagValue.getAsInt()), $S)",
                        UnmatchedVariantException.class, model.flagKey(), String.class,
                        buildPredicateDescription(model)));

        return builder.build();
    }

    private MethodSpec buildMapBasedLongResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        ClassName optionalLongType = ClassName.get("java.util", "OptionalLong");
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T flagValue = (context != null) ? flagProvider.getLong($S, context) : flagProvider.getLong($S)",
                        optionalLongType, model.flagKey(), model.flagKey());

        builder.beginControlFlow("if (flagValue.isPresent())")
                .addStatement("$T supplier = variants.get(flagValue.getAsLong())", supplierType)
                .beginControlFlow("if (supplier != null)");
        builder.addStatement("$T $L = supplier.get()", interfaceType, VARIANT_LOCAL);
        FlagValueShape.LONG.addResolvedEmission(builder, model.flagKey());
        builder.addStatement("return $L", VARIANT_LOCAL)
                .endControlFlow()
                .endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.LONG,
                CodeBlock.of("throw new $T($S, $T.valueOf(flagValue.getAsLong()), variants.keySet())",
                        UnmatchedVariantException.class, model.flagKey(), String.class));

        return builder.build();
    }

    private MethodSpec buildOrderedLongResolveMethod(FeatureModel model, ClassName interfaceType) {
        ClassName optionalLongType = ClassName.get("java.util", "OptionalLong");
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T flagValue = (context != null) ? flagProvider.getLong($S, context) : flagProvider.getLong($S)",
                        optionalLongType, model.flagKey(), model.flagKey());

        List<VariantModel> sortedVariants = model.variants().stream()
                .sorted(Comparator.comparingInt(VariantModel::order))
                .toList();

        builder.beginControlFlow("if (flagValue.isPresent())")
                .addStatement("long value = flagValue.getAsLong()");

        for (int i = 0; i < sortedVariants.size(); i++) {
            VariantModel variant = sortedVariants.get(i);
            String supplierFieldName = "variant" + i;

            if (variant.condition() != null) {
                String predFieldName = "pred" + i;
                if (variant.condition().negated()) {
                    builder.beginControlFlow("if (!$L.test(value))", predFieldName);
                } else {
                    builder.beginControlFlow("if ($L.test(value))", predFieldName);
                }
            } else {
                builder.beginControlFlow("if (value == $LL)", variant.longVariantValue());
            }

            builder.addStatement("$T $L = $L.get()", interfaceType, VARIANT_LOCAL, supplierFieldName);

            FlagValueShape.LONG.addOrderedResolvedEmission(builder, model.flagKey(), reportedVariantValue(variant));

            builder.addStatement("return $L", VARIANT_LOCAL);
            builder.endControlFlow();
        }

        builder.endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.LONG,
                CodeBlock.of("throw $T.forConditionFeature($S, $T.valueOf(flagValue.getAsLong()), $S)",
                        UnmatchedVariantException.class, model.flagKey(), String.class,
                        buildPredicateDescription(model)));

        return builder.build();
    }

    private MethodSpec buildMapBasedDoubleResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        ClassName optionalDoubleType = ClassName.get("java.util", "OptionalDouble");
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T flagValue = (context != null) ? flagProvider.getDouble($S, context) : flagProvider.getDouble($S)",
                        optionalDoubleType, model.flagKey(), model.flagKey());

        builder.beginControlFlow("if (flagValue.isPresent())")
                .addStatement("double rawValue = flagValue.getAsDouble()")
                .addStatement("$T supplier = variants.get(rawValue)", supplierType)
                .beginControlFlow("if (supplier != null)");
        builder.addStatement("$T $L = supplier.get()", interfaceType, VARIANT_LOCAL);
        FlagValueShape.DOUBLE.addResolvedEmission(builder, model.flagKey());
        builder.addStatement("return $L", VARIANT_LOCAL)
                .endControlFlow()
                .endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.DOUBLE,
                CodeBlock.of("throw new $T($S, $T.valueOf(flagValue.getAsDouble()), variants.keySet())",
                        UnmatchedVariantException.class, model.flagKey(), String.class));

        return builder.build();
    }

    private MethodSpec buildOrderedDoubleResolveMethod(FeatureModel model, ClassName interfaceType) {
        ClassName optionalDoubleType = ClassName.get("java.util", "OptionalDouble");
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T flagValue = (context != null) ? flagProvider.getDouble($S, context) : flagProvider.getDouble($S)",
                        optionalDoubleType, model.flagKey(), model.flagKey());

        List<VariantModel> sortedVariants = model.variants().stream()
                .sorted(Comparator.comparingInt(VariantModel::order))
                .toList();

        builder.beginControlFlow("if (flagValue.isPresent())")
                .addStatement("double value = flagValue.getAsDouble()");

        for (int i = 0; i < sortedVariants.size(); i++) {
            VariantModel variant = sortedVariants.get(i);
            String supplierFieldName = "variant" + i;

            if (variant.condition() != null) {
                String predFieldName = "pred" + i;
                if (variant.condition().negated()) {
                    builder.beginControlFlow("if (!$L.test(value))", predFieldName);
                } else {
                    builder.beginControlFlow("if ($L.test(value))", predFieldName);
                }
            } else if (Double.isInfinite(variant.doubleVariantValue())) {
                // value - Infinity is NaN when value is that same infinity, so the distance
                // test alone could never match the very value the variant names.
                builder.beginControlFlow("if (value == $L || $T.abs(value - $L) <= $L)",
                        doubleLiteral(variant.doubleVariantValue()), Math.class,
                        doubleLiteral(variant.doubleVariantValue()), doubleLiteral(variant.doubleDelta()));
            } else {
                // A NaN value or delta is emitted as Double.NaN and, as every comparison with
                // NaN is false, never matches.
                builder.beginControlFlow("if ($T.abs(value - $L) <= $L)",
                        Math.class, doubleLiteral(variant.doubleVariantValue()),
                        doubleLiteral(variant.doubleDelta()));
            }

            builder.addStatement("$T $L = $L.get()", interfaceType, VARIANT_LOCAL, supplierFieldName);

            FlagValueShape.DOUBLE.addOrderedResolvedEmission(builder, model.flagKey(), reportedVariantValue(variant));

            builder.addStatement("return $L", VARIANT_LOCAL);
            builder.endControlFlow();
        }

        builder.endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.DOUBLE,
                CodeBlock.of("throw $T.forConditionFeature($S, $T.valueOf(flagValue.getAsDouble()), $S)",
                        UnmatchedVariantException.class, model.flagKey(), String.class,
                        buildPredicateDescription(model)));

        return builder.build();
    }

    private MethodSpec buildMapBasedBooleanResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T<$T> flagValue = (context != null) ? flagProvider.getBoolean($S, context) : flagProvider.getBoolean($S)",
                        Optional.class, Boolean.class, model.flagKey(), model.flagKey());

        builder.beginControlFlow("if (flagValue.isPresent())")
                .addStatement("$T supplier = variants.get(flagValue.get())", supplierType)
                .beginControlFlow("if (supplier != null)");
        builder.addStatement("$T $L = supplier.get()", interfaceType, VARIANT_LOCAL);
        FlagValueShape.BOOLEAN.addResolvedEmission(builder, model.flagKey());
        builder.addStatement("return $L", VARIANT_LOCAL)
                .endControlFlow()
                .endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.BOOLEAN,
                CodeBlock.of("throw new $T($S, $T.valueOf(flagValue.get()), variants.keySet())",
                        UnmatchedVariantException.class, model.flagKey(), String.class));

        return builder.build();
    }

    private MethodSpec buildOrderedBooleanResolveMethod(FeatureModel model, ClassName interfaceType) {
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T<$T> flagValue = (context != null) ? flagProvider.getBoolean($S, context) : flagProvider.getBoolean($S)",
                        Optional.class, Boolean.class, model.flagKey(), model.flagKey());

        List<VariantModel> sortedVariants = model.variants().stream()
                .sorted(Comparator.comparingInt(VariantModel::order))
                .toList();

        builder.beginControlFlow("if (flagValue.isPresent())")
                .addStatement("boolean value = flagValue.get()");

        for (int i = 0; i < sortedVariants.size(); i++) {
            VariantModel variant = sortedVariants.get(i);
            String supplierFieldName = "variant" + i;

            if (variant.condition() != null) {
                String predFieldName = "pred" + i;
                if (variant.condition().negated()) {
                    builder.beginControlFlow("if (!$L.test(value))", predFieldName);
                } else {
                    builder.beginControlFlow("if ($L.test(value))", predFieldName);
                }
            } else {
                builder.beginControlFlow("if (value == $L)", variant.booleanVariantValue());
            }

            builder.addStatement("$T $L = $L.get()", interfaceType, VARIANT_LOCAL, supplierFieldName);

            FlagValueShape.BOOLEAN.addOrderedResolvedEmission(builder, model.flagKey(), reportedVariantValue(variant));

            builder.addStatement("return $L", VARIANT_LOCAL);
            builder.endControlFlow();
        }

        builder.endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.BOOLEAN,
                CodeBlock.of("throw $T.forConditionFeature($S, $T.valueOf(flagValue.get()), $S)",
                        UnmatchedVariantException.class, model.flagKey(), String.class,
                        buildPredicateDescription(model)));

        return builder.build();
    }

    private MethodSpec buildStringResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        if (model.hasOrderedDispatch()) {
            return buildOrderedStringResolveMethod(model, interfaceType);
        }
        return buildMapBasedStringResolveMethod(model, interfaceType, supplierType);
    }

    private MethodSpec buildMapBasedStringResolveMethod(FeatureModel model, ClassName interfaceType, ParameterizedTypeName supplierType) {
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T<$T> flagValue = (context != null) ? flagProvider.getString($S, context) : flagProvider.getString($S)",
                        Optional.class, String.class, model.flagKey(), model.flagKey())
                .addStatement("$T rawValue = flagValue.orElse(null)", String.class);

        builder.beginControlFlow("if (rawValue != null)")
                .addStatement("$T supplier = variants.get(rawValue)", supplierType)
                .beginControlFlow("if (supplier != null)");
        builder.addStatement("$T $L = supplier.get()", interfaceType, VARIANT_LOCAL);
        FlagValueShape.STRING.addResolvedEmission(builder, model.flagKey());
        builder.addStatement("return $L", VARIANT_LOCAL)
                .endControlFlow()
                .endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.STRING,
                CodeBlock.of("throw new $T($S, rawValue, variants.keySet())",
                        UnmatchedVariantException.class, model.flagKey()));

        return builder.build();
    }

    private MethodSpec buildOrderedStringResolveMethod(FeatureModel model, ClassName interfaceType) {
        MethodSpec.Builder builder = MethodSpec.methodBuilder(RESOLVE_METHOD)
                .addModifiers(Modifier.PRIVATE)
                .returns(interfaceType)
                .addStatement("$T context = $T.current()", EvaluationContext.class, FlagContext.class)
                .addStatement("$T<$T> flagValue = (context != null) ? flagProvider.getString($S, context) : flagProvider.getString($S)",
                        Optional.class, String.class, model.flagKey(), model.flagKey())
                .addStatement("$T rawValue = flagValue.orElse(null)", String.class);

        // Sort variants by order for evaluation sequence
        List<VariantModel> sortedVariants = model.variants().stream()
                .sorted(Comparator.comparingInt(VariantModel::order))
                .toList();

        builder.beginControlFlow("if (rawValue != null)");

        // Generate ordered if-else chain
        for (int i = 0; i < sortedVariants.size(); i++) {
            VariantModel variant = sortedVariants.get(i);
            String supplierFieldName = "variant" + i;

            if (variant.condition() != null) {
                // Condition-based: predicate.test(rawValue) or !predicate.test(rawValue)
                String predFieldName = "pred" + i;
                if (variant.condition().negated()) {
                    builder.beginControlFlow("if (!$L.test(rawValue))", predFieldName);
                } else {
                    builder.beginControlFlow("if ($L.test(rawValue))", predFieldName);
                }
            } else {
                // Exact match: rawValue.equals("value")
                builder.beginControlFlow("if (rawValue.equals($S))", variant.variantValue());
            }

            builder.addStatement("$T $L = $L.get()", interfaceType, VARIANT_LOCAL, supplierFieldName);

            FlagValueShape.STRING.addOrderedResolvedEmission(builder, model.flagKey(), reportedVariantValue(variant));

            builder.addStatement("return $L", VARIANT_LOCAL);
            builder.endControlFlow();
        }

        builder.endControlFlow();

        addFallbackTail(builder, model, FlagValueShape.STRING,
                CodeBlock.of("throw $T.forConditionFeature($S, rawValue, $S)",
                        UnmatchedVariantException.class, model.flagKey(),
                        buildPredicateDescription(model)));

        return builder.build();
    }

    private MethodSpec buildDispatchMethod(MethodModel method, ClassName interfaceType, FallbackStrategy fallbackStrategy) {
        // The signature is the interface's own, copied by JavaPoet from the element; only
        // the delegating body is generated here.
        MethodSpec.Builder builder = method.signature().toBuilder();
        String paramNames = method.argumentList();

        if (fallbackStrategy == FallbackStrategy.NOOP) {
            buildNoopDispatch(builder, method, interfaceType, paramNames);
        } else if (method.isVoid()) {
            builder.addStatement("$L().$L($L)", RESOLVE_METHOD, method.name(), paramNames);
        } else {
            builder.addStatement("return $L().$L($L)", RESOLVE_METHOD, method.name(), paramNames);
        }

        return builder.build();
    }

    private void buildNoopDispatch(MethodSpec.Builder builder, MethodModel method,
                                    ClassName interfaceType, String paramNames) {
        builder.addStatement("$T $L = $L()", interfaceType, DELEGATE_LOCAL, RESOLVE_METHOD);

        if (method.isVoid()) {
            builder.beginControlFlow("if ($L != null)", DELEGATE_LOCAL)
                    .addStatement("$L.$L($L)", DELEGATE_LOCAL, method.name(), paramNames)
                    .endControlFlow();
        } else {
            builder.beginControlFlow("if ($L != null)", DELEGATE_LOCAL)
                    .addStatement("return $L.$L($L)", DELEGATE_LOCAL, method.name(), paramNames)
                    .endControlFlow()
                    .addStatement("return $L", defaultValueFor(method.returnType()));
        }
    }

    /**
     * A double as Java source. {@code Double.toString} spells the non-finite values
     * {@code Infinity}, {@code -Infinity} and {@code NaN}, none of which is a Java literal,
     * so those are emitted as the {@code Double} constants.
     */
    private static CodeBlock doubleLiteral(double value) {
        if (Double.isNaN(value)) {
            return CodeBlock.of("$T.NaN", Double.class);
        }
        if (value == Double.POSITIVE_INFINITY) {
            return CodeBlock.of("$T.POSITIVE_INFINITY", Double.class);
        }
        if (value == Double.NEGATIVE_INFINITY) {
            return CodeBlock.of("$T.NEGATIVE_INFINITY", Double.class);
        }
        return CodeBlock.of("$L", value);
    }

    private static String defaultValueFor(TypeName type) {
        if (TypeName.BOOLEAN.equals(type)) {
            return "false";
        }
        if (TypeName.LONG.equals(type)) {
            return "0L";
        }
        if (TypeName.FLOAT.equals(type)) {
            return "0.0f";
        }
        if (TypeName.DOUBLE.equals(type)) {
            return "0.0d";
        }
        if (TypeName.CHAR.equals(type)) {
            return "'\\0'";
        }
        if (type.isPrimitive()) {
            return "0";
        }
        return "null";
    }


    /**
     * Builds a predicate description string for condition-based features,
     * used in UnmatchedVariantException error messages.
     */
    private static String buildPredicateDescription(FeatureModel model) {
        List<VariantModel> sortedVariants = model.variants().stream()
                .sorted(Comparator.comparingInt(VariantModel::order))
                .toList();
        return sortedVariants.stream()
                .filter(v -> v.condition() != null)
                .map(v -> {
                    String simpleName = v.condition().predicateClassName();
                    int lastDot = simpleName.lastIndexOf('.');
                    if (lastDot >= 0) {
                        simpleName = simpleName.substring(lastDot + 1);
                    }
                    return simpleName + "(order=" + v.order() + ")";
                })
                .collect(Collectors.joining(", "));
    }

    /**
     * The variant value a RESOLVED event reports when ordered dispatch matches this
     * variant (ADR-026, amended 2026-10-30): its declared value in canonical
     * {@link com.flagzen.spi.VariantKey} form, or, for a condition-only variant that
     * declares none, its fully qualified class name. Never the raw flag value, which a
     * condition or {@code @CloseTo} branch matches across an unbounded range.
     */
    private static String reportedVariantValue(VariantModel variant) {
        return variant.carriesValue() ? variant.variantKeyLiteral() : variant.qualifiedClassName();
    }

    private static TypeName variantKeyType(FeatureType featureType) {
        return switch (featureType) {
            case INT -> ClassName.get(Integer.class);
            case LONG -> ClassName.get(Long.class);
            case BOOLEAN -> ClassName.get(Boolean.class);
            case DOUBLE -> ClassName.get(Double.class);
            default -> ClassName.get(String.class);
        };
    }

    /**
     * Appends the shared fallback tail of a generated {@code $resolveVariant()} body:
     * default-variant serve, then NOOP null or the FLAG_MISSING/UNMATCHED_VALUE throws,
     * each preceded by its dispatch-event emission (event-then-return, event-then-throw;
     * ADR-026 taxonomy). The default variant is constructed before its event, so a default
     * whose constructor throws emits none. The tail is identical across all resolve shapes except for the
     * value shape and the unmatched-value exception the caller supplies.
     */
    private void addFallbackTail(MethodSpec.Builder builder, FeatureModel model,
                                 FlagValueShape shape, CodeBlock unmatchedThrow) {
        builder.beginControlFlow("if (defaultVariant != null)");
        // Construct first, then emit: a default whose constructor throws emits no event.
        builder.addStatement("$T $L = defaultVariant.get()", model.interfaceType(), VARIANT_LOCAL);
        shape.addFallbackEmission(builder, model.flagKey(), DispatchOutcome.DEFAULT_VARIANT);
        builder.addStatement("return $L", VARIANT_LOCAL);
        builder.endControlFlow();

        if (model.fallbackStrategy() == FallbackStrategy.NOOP) {
            shape.addFallbackEmission(builder, model.flagKey(), DispatchOutcome.NOOP_FALLBACK);
            builder.addStatement("return null");
            return;
        }

        builder.beginControlFlow("if ($L)", shape.absentCondition());
        builder.addStatement("notifier.dispatched($S, $T.FLAG_MISSING, null, null)",
                model.flagKey(), DispatchOutcome.class);
        builder.addStatement("throw $T.noFlagValue($S)",
                UnmatchedVariantException.class, model.flagKey());
        builder.endControlFlow();
        shape.addUnmatchedEmission(builder, model.flagKey());
        builder.addStatement(unmatchedThrow);
    }

    /**
     * The shape of the provider-returned flag value inside a generated
     * {@code $resolveVariant()} body, owning the dispatch-event emission for every exit
     * path (ADR-024/ADR-026). Typed shapes read the value from the provider optional and
     * pass the primitive through the notifier overload, which stringifies only when hooks
     * are registered (zero allocation on the hook-free fast path); the string shape holds
     * the value in a nullable {@code rawValue} local and passes it to the notifier
     * directly.
     */
    private enum FlagValueShape {

        STRING("rawValue") {
            @Override
            void addResolvedEmission(MethodSpec.Builder builder, String flagKey) {
                builder.addStatement("notifier.dispatched($S, $T.RESOLVED, rawValue, rawValue)",
                        flagKey, DispatchOutcome.class);
            }

            @Override
            void addOrderedResolvedEmission(MethodSpec.Builder builder, String flagKey, String variantValue) {
                builder.addStatement("notifier.dispatched($S, $T.RESOLVED, $S, rawValue)",
                        flagKey, DispatchOutcome.class, variantValue);
            }

            @Override
            void addFallbackEmission(MethodSpec.Builder builder, String flagKey, DispatchOutcome outcome) {
                builder.addStatement("notifier.dispatched($S, $T.$L, null, rawValue)",
                        flagKey, DispatchOutcome.class, outcome.name());
            }

            @Override
            void addUnmatchedEmission(MethodSpec.Builder builder, String flagKey) {
                builder.addStatement("notifier.dispatched($S, $T.UNMATCHED_VALUE, null, rawValue)",
                        flagKey, DispatchOutcome.class);
            }

            @Override
            String absentCondition() {
                return "rawValue == null";
            }
        },
        INT("flagValue.getAsInt()"),
        LONG("flagValue.getAsLong()"),
        DOUBLE("flagValue.getAsDouble()"),
        BOOLEAN("flagValue.get()");

        private final String rawValueExpression;

        FlagValueShape(String rawValueExpression) {
            this.rawValueExpression = rawValueExpression;
        }

        /**
         * Emits the RESOLVED event at a map-based matched-variant exit path, after the
         * variant is constructed and before it is returned, so a throwing constructor
         * emits nothing. The variant map is looked up with the flag value itself,
         * so a hit means the value equals the matched key and its string form IS the
         * canonical declared key; it serves as both variant and raw value.
         */
        void addResolvedEmission(MethodSpec.Builder builder, String flagKey) {
            builder.addStatement("notifier.dispatched($S, $T.RESOLVED, $L)",
                    flagKey, DispatchOutcome.class, rawValueExpression);
        }

        /**
         * Emits the RESOLVED event at an ordered-dispatch match branch, after the
         * variant is constructed and before it is returned, so a throwing constructor
         * emits nothing. A condition or {@code @CloseTo} branch matches a range of
         * raw values, so the variant value is the compile-time constant naming the
         * matched variant, never the raw value; typed shapes pass the primitive raw
         * value, stringified by the notifier only when hooks are registered.
         */
        void addOrderedResolvedEmission(MethodSpec.Builder builder, String flagKey, String variantValue) {
            builder.addStatement("notifier.resolved($S, $S, $L)", flagKey, variantValue, rawValueExpression);
        }

        /**
         * Emits a DEFAULT_VARIANT or NOOP_FALLBACK event. The flag value may be present
         * (carried as the raw value) or absent (nulls), so typed shapes branch on
         * presence; the string shape passes its nullable {@code rawValue} directly.
         */
        void addFallbackEmission(MethodSpec.Builder builder, String flagKey, DispatchOutcome outcome) {
            builder.beginControlFlow("if (flagValue.isPresent())")
                    .addStatement("notifier.dispatched($S, $T.$L, $L)",
                            flagKey, DispatchOutcome.class, outcome.name(), rawValueExpression)
                    .nextControlFlow("else")
                    .addStatement("notifier.dispatched($S, $T.$L, null, null)",
                            flagKey, DispatchOutcome.class, outcome.name())
                    .endControlFlow();
        }

        /** Emits the UNMATCHED_VALUE event; the flag value is known present at this path. */
        void addUnmatchedEmission(MethodSpec.Builder builder, String flagKey) {
            builder.addStatement("notifier.dispatched($S, $T.UNMATCHED_VALUE, $L)",
                    flagKey, DispatchOutcome.class, rawValueExpression);
        }

        String absentCondition() {
            return "flagValue.isEmpty()";
        }
    }

}
