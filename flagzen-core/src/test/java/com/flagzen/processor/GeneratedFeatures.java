package com.flagzen.processor;

import com.flagzen.internal.InMemoryFlagProvider;
import com.flagzen.spi.FeatureMetadata;
import com.google.testing.compile.Compilation;

import javax.tools.JavaFileObject;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

/**
 * Test support: loads the classes a compile-testing {@link Compilation} wrote and drives
 * a generated feature through its generated metadata, exactly as startup does.
 *
 * <p>Exists so a processor test can assert on BEHAVIOUR -- the generated proxy compiles
 * AND dispatches to the right variant -- rather than on the text of the generated source.
 */
final class GeneratedFeatures {

    private final ClassLoader loader;

    private GeneratedFeatures(ClassLoader loader) {
        this.loader = loader;
    }

    /**
     * Loads every class file the compilation wrote.
     *
     * @param compilation a successful compilation
     * @return a view over the compiled classes
     */
    static GeneratedFeatures of(Compilation compilation) {
        Map<String, byte[]> classes = new HashMap<>();
        for (JavaFileObject file : compilation.generatedFiles()) {
            if (file.getKind() != JavaFileObject.Kind.CLASS) {
                continue;
            }
            String path = file.toUri().getPath();
            String relative = path.substring(path.indexOf("CLASS_OUTPUT/") + "CLASS_OUTPUT/".length());
            String binaryName = relative.substring(0, relative.length() - ".class".length()).replace('/', '.');
            try (InputStream in = file.openInputStream()) {
                classes.put(binaryName, in.readAllBytes());
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }
        return new GeneratedFeatures(new ClassLoader(GeneratedFeatures.class.getClassLoader()) {
            @Override
            protected Class<?> findClass(String name) throws ClassNotFoundException {
                byte[] bytes = classes.get(name);
                if (bytes == null) {
                    throw new ClassNotFoundException(name);
                }
                return defineClass(name, bytes, 0, bytes.length);
            }
        });
    }

    /**
     * Builds the feature's proxy from its generated metadata, over a provider that
     * answers the feature's flag with {@code flagValue}.
     *
     * @param metadataBinaryName binary name of the generated metadata class
     * @param flagValue          the value the provider reports for the feature's flag
     * @return the generated proxy
     */
    Object proxy(String metadataBinaryName, String flagValue) {
        FeatureMetadata<Object> metadata = metadata(metadataBinaryName);
        InMemoryFlagProvider provider = new InMemoryFlagProvider();
        provider.set(metadata.flagKey(), flagValue);
        return metadata.createProxy(provider, metadata.variantSuppliers(), metadata.defaultVariantSupplier());
    }

    /**
     * Instantiates a generated metadata class.
     *
     * @param metadataBinaryName binary name of the generated metadata class
     * @return the metadata instance
     */
    @SuppressWarnings("unchecked")
    FeatureMetadata<Object> metadata(String metadataBinaryName) {
        try {
            return (FeatureMetadata<Object>) loader.loadClass(metadataBinaryName)
                    .getConstructor().newInstance();
        } catch (ReflectiveOperationException e) {
            throw new AssertionError("cannot instantiate " + metadataBinaryName, e);
        }
    }

    /**
     * Calls a public method on a generated proxy and returns its result, rethrowing what
     * the method itself threw.
     *
     * @param target     the proxy
     * @param methodName the method to call
     * @param argTypes   the method's parameter types
     * @param args       the arguments
     * @return the method's result
     */
    static Object call(Object target, String methodName, Class<?>[] argTypes, Object... args) throws Throwable {
        Method method = target.getClass().getMethod(methodName, argTypes);
        try {
            return method.invoke(target, args);
        } catch (InvocationTargetException e) {
            throw e.getCause();
        }
    }
}
