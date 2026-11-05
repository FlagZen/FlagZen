package com.flagzen.test;

import com.flagzen.internal.FeatureCatalog;
import com.flagzen.internal.InMemoryFlagProvider;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeEachCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.junit.jupiter.api.extension.ParameterContext;
import org.junit.jupiter.api.extension.ParameterResolver;
import org.junit.platform.commons.support.AnnotationSupport;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * JUnit 5 extension that reads {@link PinFlag} annotations and sets up
 * a test-scoped {@link TestFlagContext} with pinned flag values.
 *
 * <p>Usage:</p>
 * <pre>
 * &#64;ExtendWith(FlagZenExtension.class)
 * class MyTest {
 *     &#64;Test
 *     &#64;PinFlag(feature = "checkout-flow", variant = "PREMIUM")
 *     void testPremiumCheckout(TestFlagContext flags) {
 *         CheckoutFlow flow = flags.resolve(CheckoutFlow.class);
 *         // flow delegates to PremiumCheckout
 *     }
 * }
 * </pre>
 */
public class FlagZenExtension implements BeforeEachCallback, AfterEachCallback, ParameterResolver {

    private static final ExtensionContext.Namespace NAMESPACE =
            ExtensionContext.Namespace.create(FlagZenExtension.class);

    private static final String CONTEXT_KEY = "testFlagContext";

    @Override
    public void beforeEach(ExtensionContext context) {
        TestFlagContext testFlagContext = createContextFromFlagSource(context);

        context.getTestMethod().ifPresent(method -> applyPinFlags(method, testFlagContext));

        context.getStore(NAMESPACE).put(CONTEXT_KEY, testFlagContext);
    }

    /**
     * Resolves {@link FlagSource}: the test method's annotation first, then the nearest
     * annotated class, walking from the test class outward through the classes that enclose
     * a {@code @Nested} (inner) class. A static nested class is a test class of its own, so
     * the walk stops there, as JUnit's own enclosing-class lookup does.
     */
    private TestFlagContext createContextFromFlagSource(ExtensionContext context) {
        Optional<FlagSource> flagSource = context.getTestMethod()
                .flatMap(method -> AnnotationSupport.findAnnotation(method, FlagSource.class));
        for (Class<?> type = context.getRequiredTestClass();
             flagSource.isEmpty() && type != null;
             type = isInnerClass(type) ? type.getEnclosingClass() : null) {
            flagSource = AnnotationSupport.findAnnotation(type, FlagSource.class);
        }
        return flagSource
                .map(source -> TestFlagContext.createFromProperties(source.value()))
                .orElseGet(() -> new TestFlagContext(new InMemoryFlagProvider()));
    }

    private static boolean isInnerClass(Class<?> type) {
        return type.isMemberClass() && !Modifier.isStatic(type.getModifiers());
    }

    @Override
    public void afterEach(ExtensionContext context) {
        context.getStore(NAMESPACE).remove(CONTEXT_KEY);
    }

    /**
     * Discovered on first use, outside any class initializer, so a catalog refusal reaches
     * the test as the {@code FlagZenException} it is rather than as an
     * {@code ExceptionInInitializerError}, and a later call retries. Two threads racing the
     * first call may both discover; the results are equal.
     */
    private static volatile Set<Class<?>> featureTypes;

    /**
     * Checks whether the given type is a feature interface with registered metadata.
     * Used to determine if a test parameter can be resolved as a feature proxy.
     */
    public static boolean isFeatureType(Class<?> type) {
        Set<Class<?>> discovered = featureTypes;
        if (discovered == null) {
            discovered = discoverFeatureTypes();
            featureTypes = discovered;
        }
        return discovered.contains(type);
    }

    @Override
    public boolean supportsParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        Class<?> type = parameterContext.getParameter().getType();
        return type == TestFlagContext.class || isFeatureType(type);
    }

    @Override
    public Object resolveParameter(ParameterContext parameterContext, ExtensionContext extensionContext) {
        Class<?> type = parameterContext.getParameter().getType();
        TestFlagContext context = extensionContext.getStore(NAMESPACE).get(CONTEXT_KEY, TestFlagContext.class);
        if (type == TestFlagContext.class) {
            return context;
        }
        return context.resolve(type);
    }

    private static Set<Class<?>> discoverFeatureTypes() {
        Set<Class<?>> types = ConcurrentHashMap.newKeySet();
        types.addAll(FeatureCatalog.load().featureTypes());
        return types;
    }

    private void applyPinFlags(Method method, TestFlagContext testFlagContext) {
        PinFlag[] pinFlags = method.getAnnotationsByType(PinFlag.class);
        for (PinFlag pinFlag : pinFlags) {
            testFlagContext.pin(pinFlag.feature(), pinFlag.variant());
        }
    }
}
