package com.flagzen.acceptance.steps;

import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Acceptance support: compiles a fixture "module" on its own, into its own class
 * output directory, and installs a class loader over a chosen set of those
 * directories as the thread context class loader.
 *
 * <p>Why this exists rather than two more Gradle subprojects: the admission refusal
 * under test is GLOBAL -- it is raised while the feature catalog is built, for every
 * feature the classpath carries. A permanently installed bad fixture would therefore
 * refuse startup for every other runtime-dispatch scenario in this suite. Each
 * scenario instead builds the classpath it wants to be judged on, and takes it away
 * again afterwards.
 *
 * <p>Isolation is additive, not substitutive: the loader's parent is the application
 * loader, so {@link java.util.ServiceLoader} sees the suite's ordinary fixtures AND
 * the isolated ones, while {@code com.flagzen} classes stay loaded exactly once.
 *
 * <p>Both inputs this class needs are DECLARED by the build as system properties and
 * never read from the ambient environment: {@code java.class.path} is not consulted,
 * because Gradle is free to shorten a test worker's class path to a manifest-only jar.
 */
final class IsolatedModuleCompiler implements AutoCloseable {

    /** Class path the isolated compilations compile and run the processor against. */
    private static final String COMPILER_CLASSPATH_PROPERTY = "flagzen.acceptance.compilerClasspath";

    /** Directory the isolated compilations write their sources and classes into. */
    private static final String WORK_DIR_PROPERTY = "flagzen.acceptance.isolatedWorkDir";

    private static final String PROCESSOR = "com.flagzen.processor.FlagZenProcessor";

    private final String compilerClasspath = declaredProperty(COMPILER_CLASSPATH_PROPERTY);
    private final Path workDir = freshWorkDir();

    private URLClassLoader isolatedLoader;
    private ClassLoader previousContextLoader;

    /**
     * What one fixture compilation did: its exit status, everything javac said, and the
     * class output directory it was writing into.
     *
     * @param exitCode    javac's exit status, 0 when the module compiled
     * @param output      javac's combined standard output and error, verbatim
     * @param classOutput the directory the module's classes were written into
     */
    record CompileOutcome(int exitCode, String output, Path classOutput) {
    }

    /**
     * Whether the FlagZen annotation processor runs over a fixture module.
     *
     * <p>Not a convenience switch: it is what lets a scenario build a module of the shape
     * a module compiled by an OLDER FlagZen has -- a {@code @Feature} interface whose
     * metadata is hand-written, with no generated metadata and no generated proxy beside
     * it. Such a module cannot be produced with the processor on, because the processor
     * would emit a second metadata claiming the same feature type and the scenario would
     * then observe the duplicate-metadata refusal instead of the one it is about.
     */
    enum Processing {

        /** Run the FlagZen processor ({@code -proc:full}), as a module built by this FlagZen does. */
        ON,

        /** Do not run any processor ({@code -proc:none}), as a module built by an older FlagZen did. */
        OFF
    }

    /**
     * Compiles one fixture module and returns its class output directory.
     *
     * <p>A compilation that fails here is BROKEN, not RED: use
     * {@link #attemptCompile(String, Map, List)} instead whenever whether the module
     * compiles at all is itself the scenario's observation.
     *
     * @param moduleName    directory-safe name, also the scenario's name for the module
     * @param sources       source file path (relative, slash-separated) to source text
     * @param extraClasspath class output directories of the modules this one compiles against
     * @return the class output directory of this module
     */
    Path compile(String moduleName, Map<String, String> sources, List<Path> extraClasspath) {
        return compile(moduleName, sources, extraClasspath, Processing.ON);
    }

    /**
     * Compiles one fixture module with annotation processing on or off, and returns its
     * class output directory.
     *
     * <p>A compilation that fails here is BROKEN, not RED, exactly as for
     * {@link #compile(String, Map, List)}.
     *
     * @param moduleName    directory-safe name, also the scenario's name for the module
     * @param sources       source file path (relative, slash-separated) to source text
     * @param extraClasspath class output directories of the modules this one compiles against
     * @param processing    whether the FlagZen annotation processor runs over this module
     * @return the class output directory of this module
     */
    Path compile(String moduleName, Map<String, String> sources, List<Path> extraClasspath,
                 Processing processing) {
        CompileOutcome outcome = attemptCompile(moduleName, sources, extraClasspath, processing);
        if (outcome.exitCode() != 0) {
            throw new AssertionError(brokenSubstrate("""
                    fixture module '%s' did not compile (javac exit %d):
                    %s"""
                    .formatted(moduleName, outcome.exitCode(), outcome.output())));
        }
        return outcome.classOutput();
    }

    /**
     * Compiles one fixture module and REPORTS what javac did, instead of treating a
     * failed compilation as a broken fixture.
     *
     * <p>This is the form a scenario uses when the module's own compilability is the
     * promised behaviour -- a REQUIRED feature whose variants arrive from other modules
     * compiles only once it declares itself cross-module. Such a scenario must be able to
     * fail on its own public assertion, with a message that teaches what to make true;
     * routing it through {@link #compile} would instead report the oracle's substrate as
     * broken and tell the reader not to touch production code.
     *
     * @param moduleName    directory-safe name, also the scenario's name for the module
     * @param sources       source file path (relative, slash-separated) to source text
     * @param extraClasspath class output directories of the modules this one compiles against
     * @return what javac did, for the scenario itself to judge
     */
    CompileOutcome attemptCompile(String moduleName, Map<String, String> sources, List<Path> extraClasspath) {
        return attemptCompile(moduleName, sources, extraClasspath, Processing.ON);
    }

    /**
     * Compiles one fixture module with annotation processing on or off, and REPORTS what
     * javac did.
     *
     * @param moduleName    directory-safe name, also the scenario's name for the module
     * @param sources       source file path (relative, slash-separated) to source text
     * @param extraClasspath class output directories of the modules this one compiles against
     * @param processing    whether the FlagZen annotation processor runs over this module
     * @return what javac did, for the scenario itself to judge
     */
    CompileOutcome attemptCompile(String moduleName, Map<String, String> sources,
                                  List<Path> extraClasspath, Processing processing) {
        Path moduleRoot = workDir.resolve(moduleName);
        Path sourceRoot = moduleRoot.resolve("src");
        Path classOutput = moduleRoot.resolve("classes");
        Path generatedOutput = moduleRoot.resolve("generated");

        List<String> sourceFiles = new ArrayList<>();
        try {
            Files.createDirectories(classOutput);
            Files.createDirectories(generatedOutput);
            for (Map.Entry<String, String> source : sources.entrySet()) {
                Path file = sourceRoot.resolve(source.getKey());
                Files.createDirectories(file.getParent());
                Files.writeString(file, source.getValue());
                sourceFiles.add(file.toString());
            }
        } catch (IOException e) {
            throw new AssertionError(brokenSubstrate(
                    "fixture module '%s' could not be written under %s".formatted(moduleName, moduleRoot)), e);
        }

        List<String> command = new ArrayList<>(List.of(javacExecutable()));
        if (processing == Processing.ON) {
            // Implicit annotation processing is off on JDK 25: without -proc:full the
            // processor never runs and the module would silently produce no metadata
            // and no contribution, which would look like a product defect.
            command.addAll(List.of(
                    "-proc:full",
                    "-processor", PROCESSOR,
                    "-processorpath", compilerClasspath));
        } else {
            // -proc:none, not merely "no -processor": the module must come out with NO
            // generated metadata beside its hand-written one, which is the shape of a
            // module compiled by an older FlagZen.
            command.add("-proc:none");
        }
        command.addAll(List.of(
                "-classpath", classpathWith(extraClasspath),
                "-d", classOutput.toString(),
                "-s", generatedOutput.toString()));
        command.addAll(sourceFiles);

        return runCompiler(moduleName, command, classOutput);
    }

    /**
     * Installs a class loader over the given class output directories as the thread
     * context class loader, which is what FlagZen's startup discovery reads.
     *
     * @param classOutputDirs the directories to expose, in order
     */
    void installAsContextClassLoader(List<Path> classOutputDirs) {
        // Re-installable: the determinism observation starts the application a second
        // time over the SAME directories in the opposite order, so a previous loader is
        // released and the original context loader restored before the new one is built.
        close();
        URL[] urls = classOutputDirs.stream()
                .map(IsolatedModuleCompiler::toUrl)
                .toArray(URL[]::new);
        isolatedLoader = new URLClassLoader(urls, getClass().getClassLoader());
        previousContextLoader = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(isolatedLoader);
    }

    /**
     * Loads a class from the isolated modules.
     *
     * @param qualifiedName the fully qualified class name
     * @return the loaded class
     */
    Class<?> loadIsolated(String qualifiedName) {
        try {
            return isolatedLoader.loadClass(qualifiedName);
        } catch (ClassNotFoundException e) {
            throw new AssertionError(brokenSubstrate(
                    "isolated class %s was not produced by any compiled fixture module".formatted(qualifiedName)), e);
        }
    }

    /** Restores the previous context class loader and releases the isolated one. */
    @Override
    public void close() {
        if (previousContextLoader != null) {
            Thread.currentThread().setContextClassLoader(previousContextLoader);
            previousContextLoader = null;
        }
        if (isolatedLoader != null) {
            try {
                isolatedLoader.close();
            } catch (IOException e) {
                // Nothing the scenario can do; the loader is being discarded anyway.
            }
            isolatedLoader = null;
        }
    }

    private CompileOutcome runCompiler(String moduleName, List<String> command, Path classOutput) {
        try {
            Process process = new ProcessBuilder(command)
                    .redirectErrorStream(true)
                    .start();
            String output = new String(process.getInputStream().readAllBytes());
            int exitCode = process.waitFor();
            return new CompileOutcome(exitCode, output, classOutput);
        } catch (IOException e) {
            throw new AssertionError(brokenSubstrate(
                    "javac could not be launched for fixture module '%s'".formatted(moduleName)), e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(brokenSubstrate(
                    "compilation of fixture module '%s' was interrupted".formatted(moduleName)), e);
        }
    }

    private String classpathWith(List<Path> extraClasspath) {
        StringBuilder classpath = new StringBuilder(compilerClasspath);
        for (Path entry : extraClasspath) {
            classpath.append(java.io.File.pathSeparator).append(entry);
        }
        return classpath.toString();
    }

    private static String javacExecutable() {
        return Path.of(System.getProperty("java.home"), "bin", "javac").toString();
    }

    private static URL toUrl(Path directory) {
        try {
            return directory.toUri().toURL();
        } catch (java.net.MalformedURLException e) {
            throw new AssertionError(brokenSubstrate("directory %s is not addressable".formatted(directory)), e);
        }
    }

    private static Path freshWorkDir() {
        Path root = Path.of(declaredProperty(WORK_DIR_PROPERTY))
                .resolve("scenario-" + System.nanoTime());
        try {
            Files.createDirectories(root);
        } catch (IOException e) {
            throw new AssertionError(brokenSubstrate("work directory %s could not be created".formatted(root)), e);
        }
        return root;
    }

    private static String declaredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new AssertionError("""
                    WHAT: the declared input system property '%s' is absent from this test JVM.
                    WHY: this oracle compiles fixture modules of its own, and both the \
                    compiler class path and the work directory must be DECLARED by the build. \
                    Reading java.class.path instead would be an ambient read that silently \
                    breaks when Gradle shortens the worker class path to a manifest-only jar.
                    HOW: set '%s' as a systemProperty on the Test task in \
                    flagzen-acceptance-tests/build.gradle.kts."""
                    .formatted(name, name));
        }
        return value;
    }

    /**
     * Marks a failure of the oracle's own substrate. Such a failure is BROKEN, not RED:
     * it says nothing about whether the product admits or refuses a contribution.
     */
    private static String brokenSubstrate(String what) {
        return """
                WHAT: %s
                WHY: this is a failure of the oracle's own fixture substrate, not an \
                observation about FlagZen's admission of contributed variants -- no verdict \
                about the product may be read from it.
                HOW: repair the acceptance support -- this class and the fixture sources in \
                the calling step class -- and re-run; do not change production code in \
                response to this message."""
                .formatted(what);
    }
}
