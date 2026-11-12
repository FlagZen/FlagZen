package com.flagzen.test;

import com.flagzen.internal.FeatureCatalog;
import com.flagzen.internal.InMemoryFlagProvider;
import org.junit.jupiter.api.extension.AfterEachCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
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
 *
 * <p>Two scopes carry a {@link TestFlagContext}:</p>
 * <ul>
 *   <li><strong>Class scope</strong>, filled in {@code beforeAll} from the class-level
 *       {@link FlagSource} only. It is what {@code @BeforeAll} methods and test-class
 *       constructors receive. It is shared by every test of the class, and
 *       {@code @PinFlag} never touches it. Under {@code @TestInstance(PER_CLASS)} the
 *       constructor and {@code @BeforeAll} still get this one shared context.</li>
 *   <li><strong>Test scope</strong>, filled in {@code beforeEach} from the method-level
 *       {@link FlagSource}, else the class-level one, plus the method's {@link PinFlag}s. It is
 *       fresh per test, so tests stay isolated.</li>
 * </ul>
 */
public class FlagZenExtension implements BeforeAllCallback, BeforeEachCallback, AfterEachCallback, ParameterResolver {

    private static final ExtensionContext.Namespace NAMESPACE =
            ExtensionContext.Namespace.create(FlagZenExtension.class);

    private static final String CONTEXT_KEY = "testFlagContext";
    private static final String CLASS_CONTEXT_KEY_PREFIX = "classFlagContext:";

    @Override
    public void beforeAll(ExtensionContext context) {
        classContext(context);
    }

    /**
     * The class-scope context of the test class that {@code extensionContext} belongs to,
     * created on first use. Under {@code @TestInstance(PER_CLASS)} JUnit builds the test
     * instance before {@code beforeAll} runs, so the constructor can be the first caller;
     * the constructor and the {@code @BeforeAll} methods still get the same instance. The key
     * names the class because a store lookup walks up to the enclosing class's store, and a
     * {@code @Nested} class must not pick up the enclosing class's context.
     */
    private static TestFlagContext classContext(ExtensionContext extensionContext) {
        ExtensionContext classLevel = extensionContext;
        while (classLevel.getTestMethod().isPresent()) {
            classLevel = classLevel.getParent().orElseThrow();
        }
        Class<?> testClass = classLevel.getRequiredTestClass();
        return classLevel.getStore(NAMESPACE).getOrComputeIfAbsent(
                CLASS_CONTEXT_KEY_PREFIX + testClass.getName(),
                key -> contextFrom(findClassFlagSource(testClass)),
                TestFlagContext.class);
    }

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
        if (flagSource.isEmpty()) {
            flagSource = findClassFlagSource(context.getRequiredTestClass());
        }
        return contextFrom(flagSource);
    }

    private static Optional<FlagSource> findClassFlagSource(Class<?> testClass) {
        Optional<FlagSource> flagSource = Optional.empty();
        for (Class<?> type = testClass;
             flagSource.isEmpty() && type != null;
             type = isInnerClass(type) ? type.getEnclosingClass() : null) {
            flagSource = AnnotationSupport.findAnnotation(type, FlagSource.class);
        }
        return flagSource;
    }

    private static TestFlagContext contextFrom(Optional<FlagSource> flagSource) {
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
        if (context == null) {
            // No per-test context yet: a @BeforeAll method or a test-class constructor.
            context = classContext(extensionContext);
        }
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
