package com.flagzen.processor;

import com.flagzen.FallbackStrategy;
import com.flagzen.FeatureType;
import com.flagzen.internal.DispatchHookNotifier;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.MethodSpec;
import com.squareup.javapoet.ParameterizedTypeName;
import com.squareup.javapoet.TypeSpec;

import javax.lang.model.element.Modifier;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Generates {Feature}_FlagZenMetadata classes using JavaPoet.
 */
final class MetadataGenerator {

    /**
     * Generates the feature's metadata class.
     *
     * @param model the feature's compile-time model
     * @param accessibility whether the feature's own package can reference a given variant
     *     class; an INPUT to the two variant maps below, so no supplier the feature's
     *     package cannot compile is ever emitted (ADR-031)
     */
    JavaFile generateMetadata(FeatureModel model, VariantAccessibility accessibility) {
        ClassName interfaceType = ClassName.get(model.packageName(), model.interfaceName());
        ClassName proxyType = ClassName.get(model.packageName(), model.proxyClassName());
        ClassName flagProviderType = ClassName.get(FlagProvider.class);
        ClassName supplierOfFeature = ClassName.get(Supplier.class);
        ParameterizedTypeName supplierType = ParameterizedTypeName.get(supplierOfFeature, interfaceType);
        // Metadata always uses String keys (SPI contract)
        ParameterizedTypeName variantsMapType = ParameterizedTypeName.get(
                ClassName.get(Map.class),
                ClassName.get(String.class),
                supplierType
        );
        ParameterizedTypeName metadataType = ParameterizedTypeName.get(
                ClassName.get(FeatureMetadata.class),
                interfaceType
        );

        TypeSpec.Builder metadataBuilder = TypeSpec.classBuilder(model.metadataClassName())
                .addModifiers(Modifier.PUBLIC)
                .addSuperinterface(metadataType);

        // featureType()
        metadataBuilder.addMethod(MethodSpec.methodBuilder("featureType")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(ParameterizedTypeName.get(ClassName.get(Class.class), interfaceType))
                .addStatement("return $T.class", interfaceType)
                .build());

        // flagKey()
        metadataBuilder.addMethod(MethodSpec.methodBuilder("flagKey")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(String.class)
                .addStatement("return $S", model.flagKey())
                .build());

        // fallbackStrategy()
        metadataBuilder.addMethod(MethodSpec.methodBuilder("fallbackStrategy")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(FallbackStrategy.class)
                .addStatement("return $T.$L", FallbackStrategy.class, model.fallbackStrategy().name())
                .build());

        // The feature's own variants that its OWN PACKAGE can reference. Both variant maps
        // below are built from this ONE filtered list, so they stay keyed alike -- the
        // invariant variantClassNames() states about variantSuppliers().
        List<VariantModel> referenceableVariants = referenceableVariants(model, accessibility);

        // variantSuppliers()
        metadataBuilder.addMethod(buildVariantSuppliersMethod(referenceableVariants, supplierType,
                variantsMapType));

        // variantClassNames() -- what the merge dedupes a same-module contribution against
        metadataBuilder.addMethod(buildVariantClassNamesMethod(referenceableVariants));

        // declaredVariantValues() -- what startup judges a contributed value against
        metadataBuilder.addMethod(buildDeclaredVariantValuesMethod(model));

        // defaultVariantSupplier()
        metadataBuilder.addMethod(buildDefaultVariantSupplierMethod(model, supplierType));

        // defaultVariantClassName() -- what merges this baked default and that same class's
        // own generated default contribution into ONE claimant of the default slot
        metadataBuilder.addMethod(buildDefaultVariantClassNameMethod(model));

        // createProxy() -- 3-arg SPI method delegates to the notifier-aware 4-arg form
        metadataBuilder.addMethod(buildDelegatingCreateProxyMethod(interfaceType, flagProviderType,
                variantsMapType, supplierType));

        // createProxy() -- 4-arg form wires the DispatchHookNotifier into the proxy
        metadataBuilder.addMethod(buildCreateProxyMethod(model, interfaceType, proxyType,
                flagProviderType, variantsMapType, supplierType));

        // orderedDispatch() -- read from the SAME predicate ProxyGenerator chooses the
        // baked ordered proxy by, so the metadata's self-report cannot drift from the
        // shape of the proxy it describes.
        metadataBuilder.addMethod(MethodSpec.methodBuilder("orderedDispatch")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(boolean.class)
                .addStatement("return $L", model.hasOrderedDispatch())
                .build());

        // valueType() -- the only runtime channel for the declared value type, read from
        // the SAME compile-time fact the typed map conversion below is generated from. The
        // parse itself is written twice -- here as generated literals, and in VariantKey for
        // the startup guard -- so the two must be kept in step by hand.
        metadataBuilder.addMethod(buildValueTypeMethod(model));

        // crossModuleDeclared() -- the author's declaration that this feature's variants
        // arrive from other modules. The only runtime channel for it: @Feature is
        // CLASS-retained, so a loaded feature interface cannot be asked (ADR-032).
        metadataBuilder.addMethod(MethodSpec.methodBuilder("crossModuleDeclared")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(boolean.class)
                .addStatement("return $L", model.crossModuleDeclared())
                .build());

        // metadataVersion() -- 3, because the six version-3 members are now all generated
        // above. Reporting 2 from metadata that implements all of version 3 would make the
        // SPI's own contract marker (ADR-025) lie about the jar it is stamped on.
        metadataBuilder.addMethod(MethodSpec.methodBuilder("metadataVersion")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(int.class)
                .addStatement("return 3")
                .build());

        TypeSpec metadataClass = metadataBuilder.build();
        return JavaFile.builder(model.packageName(), metadataClass).build();
    }

    /**
     * Keeps the feature's own variants whose class the feature's package can reference.
     *
     * <p>Unconditional -- no ordered-dispatch special case. An ordered feature's generated
     * {@code createProxy} ignores the variants map entirely, so filtering its vestigial
     * metadata map changes nothing observable, and a per-shape exception here would be a
     * second rule to keep in step with the first.
     */
    private List<VariantModel> referenceableVariants(FeatureModel model,
                                                      VariantAccessibility accessibility) {
        List<VariantModel> kept = new ArrayList<>();
        for (VariantModel variant : model.variants()) {
            // A condition-only variant has no value, so it has no key in a value-keyed map.
            if (variant.carriesValue()
                    && accessibility.referenceableFromFeaturePackage(variant.qualifiedClassName())) {
                kept.add(variant);
            }
        }
        return kept;
    }

    private MethodSpec buildVariantSuppliersMethod(List<VariantModel> variants,
                                                    ParameterizedTypeName supplierType,
                                                    ParameterizedTypeName variantsMapType) {
        MethodSpec.Builder builder = MethodSpec.methodBuilder("variantSuppliers")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(variantsMapType);

        if (variants.isEmpty()) {
            builder.addStatement("return $T.of()", Map.class);
        } else {
            CodeBlock.Builder mapBuilder = CodeBlock.builder().add("return $T.of(", Map.class);
            for (int i = 0; i < variants.size(); i++) {
                VariantModel variant = variants.get(i);
                if (i > 0) mapBuilder.add(",");
                // Metadata always uses string keys (SPI contract)
                mapBuilder.add("\n    $S, ($T) $T::new",
                        variant.variantKeyLiteral(),
                        supplierType,
                        ClassName.bestGuess(variant.qualifiedClassName()));
            }
            mapBuilder.add(")");
            builder.addStatement(mapBuilder.build());
        }

        return builder.build();
    }

    /**
     * Builds {@code variantClassNames()}: the class behind each of this feature's own
     * variant suppliers, under the same canonical keys {@code variantSuppliers()} uses.
     *
     * <p>Every same-module variant now reaches the catalog twice -- once baked into this
     * map and once as a generated contribution. This method is what lets the merge
     * recognise the second as the same class rather than a competing claim.
     *
     * <p>Built from the SAME filtered list as {@code variantSuppliers()}. Keeping a name
     * whose supplier was withheld would merge correctly today -- the merge gates on the
     * supplier map -- but it would falsify the invariant this method's contract states,
     * for the next reader and for any future rule that keys on names.
     */
    private MethodSpec buildVariantClassNamesMethod(List<VariantModel> variants) {
        ParameterizedTypeName namesMapType = ParameterizedTypeName.get(
                ClassName.get(Map.class), ClassName.get(String.class), ClassName.get(String.class));
        MethodSpec.Builder builder = MethodSpec.methodBuilder("variantClassNames")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(namesMapType);

        Map<String, String> namesByKey = new LinkedHashMap<>();
        for (VariantModel variant : variants) {
            namesByKey.putIfAbsent(variant.variantKeyLiteral(), variant.qualifiedClassName());
        }

        if (namesByKey.isEmpty()) {
            builder.addStatement("return $T.of()", Map.class);
            return builder.build();
        }

        CodeBlock.Builder mapBuilder = CodeBlock.builder().add("return $T.of(", Map.class);
        boolean first = true;
        for (Map.Entry<String, String> entry : namesByKey.entrySet()) {
            if (!first) {
                mapBuilder.add(",");
            }
            first = false;
            mapBuilder.add("\n    $S, $S", entry.getKey(), entry.getValue());
        }
        mapBuilder.add(")");
        builder.addStatement(mapBuilder.build());
        return builder.build();
    }

    /**
     * Builds {@code declaredVariantValues()}: for a {@code STRING} feature, the constants
     * of its own {@code Variant} enum in declaration order -- an empty list when it declares
     * none, so "declares no values" stays distinguishable from "does not report them". Every
     * other type reports {@code Optional.empty()}: a typed feature's variants are keyed by
     * their canonical typed value, which no enum constant can equal, and the processor
     * already refuses a {@code Variant} enum on a typed feature.
     */
    private MethodSpec buildDeclaredVariantValuesMethod(FeatureModel model) {
        ParameterizedTypeName returnType = ParameterizedTypeName.get(
                ClassName.get(Optional.class),
                ParameterizedTypeName.get(ClassName.get(List.class), ClassName.get(String.class)));
        MethodSpec.Builder builder = MethodSpec.methodBuilder("declaredVariantValues")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(returnType);

        // A Variant enum names STRING values only. A typed feature's variants are keyed by
        // their canonical typed value ("3", "true"), which no enum constant can equal, so
        // reporting the constants would refuse every typed contribution as undeclared.
        // Such a feature reports nothing, which constrains nothing at startup.
        if (model.featureType() != FeatureType.STRING) {
            builder.addStatement("return $T.empty()", Optional.class);
            return builder.build();
        }

        CodeBlock.Builder values = CodeBlock.builder().add("return $T.of($T.of(", Optional.class, List.class);
        boolean first = true;
        for (String declaredValue : model.declaredVariantValues()) {
            if (!first) {
                values.add(", ");
            }
            first = false;
            values.add("$S", declaredValue);
        }
        values.add("))");
        builder.addStatement(values.build());
        return builder.build();
    }

    /**
     * Builds {@code valueType()}: the {@code FeatureType} this feature's {@code @Feature}
     * declares, reported as {@code Optional.of(...)} so a consumer can tell it apart from
     * metadata that reports no type at all.
     */
    private MethodSpec buildValueTypeMethod(FeatureModel model) {
        return MethodSpec.methodBuilder("valueType")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(ParameterizedTypeName.get(ClassName.get(Optional.class),
                        ClassName.get(FeatureType.class)))
                .addStatement("return $T.of($T.$L)", Optional.class, FeatureType.class,
                        model.featureType().name())
                .build();
    }

    private MethodSpec buildDelegatingCreateProxyMethod(ClassName interfaceType,
                                                        ClassName flagProviderType,
                                                        ParameterizedTypeName variantsMapType,
                                                        ParameterizedTypeName supplierType) {
        return MethodSpec.methodBuilder("createProxy")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(interfaceType)
                .addParameter(flagProviderType, "flagProvider")
                .addParameter(variantsMapType, "variants")
                .addParameter(supplierType, "defaultVariant")
                .addStatement("return createProxy(flagProvider, variants, defaultVariant, $T.NOOP)",
                        DispatchHookNotifier.class)
                .build();
    }

    private MethodSpec buildCreateProxyMethod(FeatureModel model, ClassName interfaceType,
                                                ClassName proxyType, ClassName flagProviderType,
                                                ParameterizedTypeName variantsMapType,
                                                ParameterizedTypeName supplierType) {
        MethodSpec.Builder builder = MethodSpec.methodBuilder("createProxy")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(interfaceType)
                .addParameter(flagProviderType, "flagProvider")
                .addParameter(variantsMapType, "variants")
                .addParameter(supplierType, "defaultVariant")
                .addParameter(DispatchHookNotifier.class, "notifier");

        if (model.hasOrderedDispatch()) {
            // Ordered dispatch proxy: constructor takes (flagProvider, defaultVariant, fallbackStrategy, notifier)
            builder.addStatement("return new $T(flagProvider, defaultVariant, $T.$L, notifier)",
                    proxyType, FallbackStrategy.class, model.fallbackStrategy().name());
        } else if (model.featureType() == FeatureType.INT) {
            buildTypedMapConversion(builder, proxyType, supplierType,
                    Integer.class, "parseInt", model);
        } else if (model.featureType() == FeatureType.LONG) {
            buildTypedMapConversion(builder, proxyType, supplierType,
                    Long.class, "parseLong", model);
        } else if (model.featureType() == FeatureType.DOUBLE) {
            buildTypedMapConversion(builder, proxyType, supplierType,
                    Double.class, "parseDouble", model);
        } else if (model.featureType() == FeatureType.BOOLEAN) {
            buildTypedMapConversion(builder, proxyType, supplierType,
                    Boolean.class, "parseBoolean", model);
        } else {
            builder.addStatement("return new $T(flagProvider, variants, defaultVariant, $T.$L, notifier)",
                    proxyType, FallbackStrategy.class, model.fallbackStrategy().name());
        }

        return builder.build();
    }

    private void buildTypedMapConversion(MethodSpec.Builder builder, ClassName proxyType,
                                          ParameterizedTypeName supplierType,
                                          Class<?> boxedType, String parseMethod,
                                          FeatureModel model) {
        ParameterizedTypeName typedMapType = ParameterizedTypeName.get(
                ClassName.get(Map.class),
                ClassName.get(boxedType),
                supplierType
        );
        String varName = boxedType.getSimpleName().toLowerCase() + "Variants";
        builder.addStatement("$T $L = new $T<>()", typedMapType, varName, ClassName.get("java.util", "HashMap"));
        builder.addStatement("variants.forEach((k, v) -> $L.put($T.$L(k), v))",
                varName, boxedType, parseMethod);
        builder.addStatement("return new $T(flagProvider, $L, defaultVariant, $T.$L, notifier)",
                proxyType, varName, FallbackStrategy.class, model.fallbackStrategy().name());
    }

    /**
     * Builds {@code defaultVariantClassName()}: the class behind
     * {@code defaultVariantSupplier()}, or null when this feature's own module holds no
     * {@code @DefaultVariant}.
     *
     * <p>Read from the SAME model field the supplier is generated from, so the name and the
     * supplier it describes cannot drift. This is what lets the merge recognise this
     * feature's own default and that class's generated default contribution as one
     * claimant rather than two.
     */
    private MethodSpec buildDefaultVariantClassNameMethod(FeatureModel model) {
        MethodSpec.Builder builder = MethodSpec.methodBuilder("defaultVariantClassName")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(String.class);
        if (model.defaultVariantClassName() == null) {
            builder.addStatement("return null");
            return builder.build();
        }
        builder.addStatement("return $S", model.defaultVariantClassName());
        return builder.build();
    }

    private MethodSpec buildDefaultVariantSupplierMethod(FeatureModel model,
                                                          ParameterizedTypeName supplierType) {
        MethodSpec.Builder builder = MethodSpec.methodBuilder("defaultVariantSupplier")
                .addAnnotation(Override.class)
                .addModifiers(Modifier.PUBLIC)
                .returns(supplierType);

        if (model.defaultVariantClassName() != null) {
            builder.addStatement("return ($T) $T::new",
                    supplierType,
                    ClassName.bestGuess(model.defaultVariantClassName()));
        } else {
            builder.addStatement("return null");
        }

        return builder.build();
    }
}
