package com.flagzen.processor;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.DispatchHook;
import com.google.testing.compile.Compilation;

import javax.tools.JavaFileObject;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

import static com.google.testing.compile.CompilationSubject.assertThat;
import static com.google.testing.compile.Compiler.javac;

/**
 * Runs what the processor generated: writes a successful compilation's class files to a
 * fresh directory, loads them in their own class loader, and dispatches a feature through
 * a real {@link FeatureDispatcher} discovered over {@code ServiceLoader}.
 *
 * <p>Exists so a processor test can assert on DISPATCH -- which class answers a flag value
 * -- rather than on the text of generated source, which can look right and still dispatch
 * wrongly.
 */
final class DispatchHarness {

    private final List<Path> classOutputs;

    private DispatchHarness(List<Path> classOutputs) {
        this.classOutputs = classOutputs;
    }

    /**
     * Takes the class files of compilations that must each have succeeded -- one per
     * module, so a cross-module arrangement runs on one assembled classpath.
     */
    static DispatchHarness of(Compilation... modules) {
        List<Path> outputs = new ArrayList<>();
        for (Compilation module : modules) {
            outputs.add(classOutput(module));
        }
        return new DispatchHarness(outputs);
    }

    /** Writes a successful compilation's class output to a fresh directory. */
    static Path classOutput(Compilation compilation) {
        assertThat(compilation).succeeded();
        try {
            Path directory = Files.createTempDirectory("flagzen-dispatch-harness");
            for (JavaFileObject file : compilation.generatedFiles()) {
                String path = file.toUri().getPath();
                int marker = path.indexOf("/CLASS_OUTPUT/");
                if (marker < 0) {
                    continue;
                }
                Path target = directory.resolve(path.substring(marker + "/CLASS_OUTPUT/".length()));
                Files.createDirectories(target.getParent());
                try (InputStream in = file.openInputStream()) {
                    Files.copy(in, target);
                }
            }
            return directory;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Compiles a second module against the first one's class output, as a build that
     * depends on the first module's jar would.
     */
    static Compilation compileAgainst(Compilation dependency, JavaFileObject... sources) {
        List<File> classpath = new ArrayList<>();
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            classpath.add(new File(entry));
        }
        classpath.add(classOutput(dependency).toFile());
        return javac().withProcessors(new FlagZenProcessor()).withClasspath(classpath).compile(sources);
    }

    /**
     * Resolves the feature under a provider that answers {@code flagValue} for every key,
     * calls the no-arg {@code method} on the proxy and returns its result.
     */
    Object dispatch(String featureClassName, String method, String flagValue) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try (URLClassLoader loader = new URLClassLoader(urls(), DispatchHarness.class.getClassLoader())) {
            thread.setContextClassLoader(loader);
            Class<?> featureType = Class.forName(featureClassName, true, loader);
            FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c.provider(key -> Optional.of(flagValue)));
            Object proxy = dispatcher.resolve(featureType);
            return featureType.getMethod(method).invoke(proxy);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof RuntimeException runtime) {
                throw runtime;
            }
            throw new IllegalStateException(e.getCause());
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    /**
     * Resolves the feature once, under a dispatcher with {@code hook} registered, then
     * calls the no-arg {@code method} once per flag value, the provider answering each
     * value in turn -- so a hook observes one dispatch event per value.
     */
    void dispatchEach(String featureClassName, String method, DispatchHook hook, String... flagValues) {
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try (URLClassLoader loader = new URLClassLoader(urls(), DispatchHarness.class.getClassLoader())) {
            thread.setContextClassLoader(loader);
            Class<?> featureType = Class.forName(featureClassName, true, loader);
            AtomicReference<String> current = new AtomicReference<>();
            FeatureDispatcher dispatcher = FlagZen.dispatcher(c -> c
                    .provider(key -> Optional.ofNullable(current.get()))
                    .hook(hook));
            Object proxy = dispatcher.resolve(featureType);
            for (String flagValue : flagValues) {
                current.set(flagValue);
                featureType.getMethod(method).invoke(proxy);
            }
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private URL[] urls() throws IOException {
        URL[] urls = new URL[classOutputs.size()];
        for (int i = 0; i < urls.length; i++) {
            urls[i] = classOutputs.get(i).toUri().toURL();
        }
        return urls;
    }
}
