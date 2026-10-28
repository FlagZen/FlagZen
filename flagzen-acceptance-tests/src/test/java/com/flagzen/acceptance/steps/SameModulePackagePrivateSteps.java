package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import io.cucumber.java.After;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.io.IOException;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for the package-private variant declared in ANOTHER PACKAGE OF
 * THE FEATURE'S OWN MODULE: one library, an api package and an impl package, with
 * the implementation kept off the library's public surface.
 *
 * <p>Two driving ports, one per half of the behaviour, and nothing else:
 * <ul>
 *   <li>the Java compiler running the published annotation processor, reached as a
 *       module's build is, for whether such a module can be built at all;</li>
 *   <li>{@link FlagZen#dispatcher(java.util.function.Consumer)} with a step-local
 *       {@link FlagProvider}, for whether the variant then answers.</li>
 * </ul>
 * No {@code com.flagzen.internal} or {@code com.flagzen.processor} type is named: a
 * developer meets this behaviour as a build that succeeds and a call that is handled,
 * or not at all.
 *
 * <p>The module is compiled by real javac at scenario time ({@link
 * IsolatedModuleCompiler}) rather than installed as a permanent Gradle fixture
 * subproject. That is load-bearing for this oracle: while the behaviour is missing,
 * the module does not compile, and a permanent subproject would fail the BUILD before
 * any scenario ran — reporting the oracle's substrate as broken instead of letting the
 * promise fail on a public assertion that says what to make true.
 */
public class SameModulePackagePrivateSteps {

    private static final String API_PACKAGE = "com.flagzen.acceptance.crossmodule.samemodule.api";
    private static final String IMPL_PACKAGE = "com.flagzen.acceptance.crossmodule.samemodule.impl";

    private IsolatedModuleCompiler compiler;

    private String featureName;
    private String flagKey;
    private List<String> declaredValues;

    /** Source files of the single module under test, api half first. */
    private final Map<String, String> moduleSources = new LinkedHashMap<>();

    /** Declared variant value to the simple name of the class that implements it. */
    private final Map<String, String> variantClassByValue = new LinkedHashMap<>();

    /** Declared variant value to the behaviour that class returns. */
    private final Map<String, String> behaviourByValue = new LinkedHashMap<>();

    /** Simple names of the variants this scenario declared PUBLIC. */
    private final java.util.Set<String> publicVariants = new java.util.LinkedHashSet<>();

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();

    private IsolatedModuleCompiler.CompileOutcome buildOutcome;
    private FeatureDispatcher dispatcher;
    private RuntimeException startupFailure;

    @After("@US-XM-11")
    public void releaseScenarioResources() {
        if (compiler != null) {
            compiler.close();
        }
    }

    // --- Given: one module, an api package and an impl package ---

    @Given("the module publishes the feature {string} with flag key {string} declaring the variant values {string}")
    public void theModulePublishesTheFeature(String feature, String key, String values) {
        this.featureName = feature;
        this.flagKey = key;
        this.declaredValues = splitValues(values);
        moduleSources.put(sourcePath(API_PACKAGE, feature), featureSource(feature, key, declaredValues));
    }

    @And("that same module implements {string} with the package-private variant {string} in another of its own packages")
    public void thatSameModuleImplementsWithAPackagePrivateVariant(String value, String className) {
        declareVariant(value, className, false);
    }

    @And("that same module implements {string} with the public variant {string} in that same other package")
    public void thatSameModuleImplementsWithAPublicVariant(String value, String className) {
        declareVariant(value, className, true);
    }

    // --- When: the two stimuli, one per scenario ---

    @When("the developer builds that module")
    public void theDeveloperBuildsThatModule() {
        buildOutcome = compiler().attemptCompile("same-module-" + flagKey, Map.copyOf(moduleSources), List.of());
    }

    @And("that module was built")
    public void thatModuleWasBuilt() {
        theDeveloperBuildsThatModule();
        // The chained Given of the dispatch scenario is the preceding scenario's
        // Given + When. Its outcome is asserted here with the same product-teaching
        // message, so a module that cannot be built reads as the behaviour it is and
        // never as a broken oracle substrate.
        thatModuleCompiles();
    }

    @When("the application starts over that module")
    public void theApplicationStartsOverThatModule() {
        // Additive, never substitutive: the suite's ordinary fixtures stay visible, so
        // this startup is judged on a realistic classpath rather than on one module alone.
        compiler().installAsContextClassLoader(List.of(buildOutcome.classOutput()));
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        try {
            dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        } catch (RuntimeException e) {
            startupFailure = e;
        }
    }

    // --- Then: the build, and the dispatch it enables ---

    @Then("that module compiles")
    public void thatModuleCompiles() {
        String packagePrivate = variantClassByValue.entrySet().stream()
                .filter(entry -> !publicVariants.contains(entry.getValue()))
                .map(Map.Entry::getValue)
                .findFirst()
                .orElse("the package-private variant");
        assertThat(buildOutcome.exitCode())
                .as("""
                        WHAT: the module publishing '%s' and implementing one of its declared \
                        values with the top-level package-private class %s, in another package \
                        of that SAME module, did not build. javac said:
                        %s
                        WHY: this is the arrangement a library author reaches for first — an \
                        api package and an impl package in one module — and it is the only \
                        placement of a package-private variant that cannot be built. Nothing \
                        the author wrote is illegal: the uncompilable reference is one FlagZen \
                        generated, a supplier for a class it placed in the FEATURE'S package, \
                        where that class is not visible. The author meets it as a compiler \
                        error inside code they never wrote and cannot edit, and their only \
                        remedies are to widen the class to public — publishing an \
                        implementation detail every consumer can then import and subclass — or \
                        to move it into the feature's own package.
                        HOW: make the variant's effective accessibility an INPUT to metadata \
                        generation, so the reference is never emitted. Emit a supplier and its \
                        class name into the feature's own metadata only for a variant that \
                        package can reference: one whose package equals the feature's, or whose \
                        own type and every enclosing type are public. Filter BOTH the supplier \
                        map and the class-name map by that same predicate, so they stay keyed \
                        alike. The variant stays reachable through the contribution generated \
                        in its OWN package, which already compiles today — do not add a \
                        validation, a diagnostic or a refusal for a shape the author is \
                        entitled to write.
                        """
                        .formatted(featureName, packagePrivate, buildOutcome.output()))
                .isZero();
        assertFixtureDiscriminators();
    }

    /**
     * Proves the three facts this behaviour is ABOUT on the classes javac actually
     * produced, instead of leaving them true only by construction of the source text
     * above: the package-private variant is not public, it sits in a DIFFERENT package
     * than its feature, and both come from ONE code source — the same module.
     */
    private void assertFixtureDiscriminators() {
        try (URLClassLoader probe = new URLClassLoader(
                new URL[] {buildOutcome.classOutput().toUri().toURL()}, getClass().getClassLoader())) {
            Class<?> feature = probe.loadClass(API_PACKAGE + "." + featureName);
            for (Map.Entry<String, String> entry : variantClassByValue.entrySet()) {
                String simpleName = entry.getValue();
                Class<?> variant = probe.loadClass(IMPL_PACKAGE + "." + simpleName);
                boolean shouldBePublic = publicVariants.contains(simpleName);
                assertThat(Modifier.isPublic(variant.getModifiers()))
                        .as("""
                                WHAT: the compiled variant %s is %s, but this scenario \
                                declared it %s (modifiers: %s).
                                WHY: the two variants are this oracle's contrast pair — one \
                                package-private, one public, in the same package. If the \
                                package-private one came out public, the promise under test \
                                would be untested and the scenario green for free.
                                HOW: repair the fixture source in this step class; do not \
                                change production code for this message."""
                                .formatted(simpleName,
                                        Modifier.isPublic(variant.getModifiers()) ? "PUBLIC" : "package-private",
                                        shouldBePublic ? "public" : "package-private",
                                        Modifier.toString(variant.getModifiers())))
                        .isEqualTo(shouldBePublic);
                assertThat(variant.getEnclosingClass())
                        .as("""
                                WHAT: the compiled variant %s is a nested class.
                                WHY: a nested variant is a different, separately refused \
                                shape; only the TOP-LEVEL case is promised here.
                                HOW: repair the fixture source in this step class."""
                                .formatted(simpleName))
                        .isNull();
                assertThat(variant.getPackageName())
                        .as("""
                                WHAT: the compiled variant %s shares the feature's package \
                                %s, so this scenario is no longer observing a variant in \
                                ANOTHER package of the module.
                                WHY: same-package placement already works today — it is the \
                                guard scenario further down, not this one. A fixture that \
                                drifted into the feature's package would make this scenario \
                                pass without the behaviour existing.
                                HOW: repair the fixture source in this step class."""
                                .formatted(simpleName, feature.getPackageName()))
                        .isNotEqualTo(feature.getPackageName());
                assertThat(codeSourceOf(variant))
                        .as("""
                                WHAT: the compiled variant %s and its feature %s do not come \
                                from one code source (%s versus %s).
                                WHY: 'another package of the feature's OWN module' is the \
                                whole point of this scenario. Two code sources would make it \
                                the cross-module scenario, which already works, and the \
                                driving case would go unobserved.
                                HOW: repair the fixture substrate so both halves compile into \
                                one class output directory."""
                                .formatted(simpleName, featureName, codeSourceOf(variant), codeSourceOf(feature)))
                        .isEqualTo(codeSourceOf(feature));
            }
        } catch (IOException | ClassNotFoundException | RuntimeException e) {
            throw new AssertionError("""
                    WHAT: the compiled fixture classes of the same-module scenario could not \
                    be introspected (%s).
                    WHY: this is a failure of the oracle's own substrate, not an observation \
                    about FlagZen — no verdict about the product may be read from it.
                    HOW: repair this step class and its fixture sources; do not change \
                    production code in response to this message."""
                    .formatted(e), e);
        }
    }

    private static String codeSourceOf(Class<?> type) {
        return String.valueOf(type.getProtectionDomain().getCodeSource().getLocation());
    }

    @Then("flag value {string} is served by the package-private {string} variant")
    public void flagValueIsServedByThePackagePrivateVariant(String value, String className) {
        String observed = dispatchResultFor(value);
        assertThat(observed)
                .as("""
                        WHAT: flag '%s' set to '%s' was not handled by the package-private \
                        variant %s, declared in another package of the feature's own module. \
                        The dispatch %s.
                        WHY: building such a module is only half the promise. If the supplier \
                        is withheld from the feature's own metadata and nothing else carries \
                        the variant, the developer trades a compiler error for a worse \
                        outcome: a module that builds and then refuses the value at runtime, \
                        in production, for whoever first sets that flag. The variant must \
                        still answer.
                        WHY (reachability): the contribution generated in the VARIANT'S own \
                        package can hold a compiled %s::new method reference, because there \
                        the class is visible. That is the route that must carry it.
                        HOW: keep generating the per-(variant, feature) contribution in the \
                        variant's own package and merging it into the feature's variant map at \
                        startup. Withholding the supplier from the feature's metadata must \
                        remove the uncompilable reference and nothing else.
                        """
                        .formatted(flagKey, value, className, "returned '" + observed + "'", className))
                .isEqualTo(behaviourByValue.get(value));
    }

    @And("flag value {string} is still served by the public {string} variant beside it")
    public void flagValueIsStillServedByThePublicVariantBesideIt(String value, String className) {
        String observed = dispatchResultFor(value);
        assertThat(observed)
                .as("""
                        WHAT: flag '%s' set to '%s' was not handled by %s, the PUBLIC variant \
                        sitting in the very same package as the package-private one. The \
                        dispatch %s.
                        WHY: the narrowed filter must not cost the public out-of-package \
                        variant its dispatch. The two declared values %s are the population \
                        here, and BOTH must still be served, by whichever route the merge \
                        carries them. This observation alone does not discriminate an \
                        over-broad fix — every variant also reaches the merge through its own \
                        generated contribution, so a fix that dropped every out-of-package \
                        variant from the feature's own metadata would still serve this value. \
                        The step below is that falsifier.
                        HOW: merge the feature's own metadata with the contributions and \
                        serve each declared value from the merged map.
                        """
                        .formatted(flagKey, value, className, "returned '" + observed + "'", declaredValues))
                .isEqualTo(behaviourByValue.get(value));
    }

    @And("the feature's own metadata still carries the public {string} variant")
    public void theFeaturesOwnMetadataStillCarriesThePublicVariant(String className) {
        String value = variantClassByValue.entrySet().stream()
                .filter(entry -> entry.getValue().equals(className))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElseThrow();
        Class<?> featureType = compiler().loadIsolated(API_PACKAGE + "." + featureName);
        FeatureMetadata metadata = ServiceLoader.load(FeatureMetadata.class, featureType.getClassLoader()).stream()
                .map(ServiceLoader.Provider::get)
                .filter(candidate -> candidate.featureType().equals(featureType))
                .findFirst()
                .orElse(null);
        assertThat(metadata)
                .as("""
                        WHAT: the module built for feature '%s' publishes no FeatureMetadata \
                        for that feature type at all.
                        WHY: the feature's own metadata is the route that must KEEP carrying \
                        every variant its package can reference. If it is missing entirely, \
                        the module lost its generated metadata rather than narrowing it.
                        HOW: keep generating one metadata per @Feature interface and keep \
                        registering it; only its variant maps change."""
                        .formatted(featureName))
                .isNotNull();
        assertThat(metadata.variantSuppliers().keySet())
                .as("""
                        WHAT: the generated metadata of feature '%s' no longer carries a \
                        supplier for value '%s', implemented by the PUBLIC variant %s. It \
                        carries %s.
                        WHY: this is the oracle's falsifier against an over-broad fix. \
                        Dropping every variant that merely lives outside the feature's \
                        package would make the module compile and every dispatch observation \
                        above still pass, because each variant also arrives through its own \
                        contribution — and it would silently empty the feature's own metadata \
                        of variants it could always reference, leaving the whole feature \
                        dependent on a service file that shading routinely drops.
                        HOW: key the filter on the PROPERTY — can the feature's package \
                        reference this type — never on the package differing. A public \
                        top-level type with public enclosing types is referenceable from \
                        anywhere and must stay in the feature's own metadata, together with \
                        its entry in the class-name map."""
                        .formatted(featureName, value, className, metadata.variantSuppliers().keySet()))
                .contains(value);
    }

    @And("the same-module startup raised no refusal")
    public void theSameModuleStartupRaisedNoRefusal() {
        assertThat(startupFailure)
                .as("""
                        WHAT: starting the application over that module raised %s instead of \
                        handing back a dispatcher.
                        WHY: this distinguishes a variant that merely moved routes from one \
                        that broke the merge. A same-module variant's value arrives TWICE — \
                        once from the feature's own metadata, once from that variant's own \
                        generated contribution — and for the package-private one the metadata \
                        half is now deliberately absent. A merge that refused either the \
                        duplicate or the newly one-sided value would stop every application \
                        built this way.
                        HOW: merge by (feature, variant value) with class-name equality, so an \
                        identical contributing class name deduplicates to one entry and a \
                        value carried by only one route is admitted unchanged.
                        """
                        .formatted(describeFailure()))
                .isNull();
        assertThat(dispatcher)
                .as("""
                        WHAT: startup over that module produced no dispatcher.
                        WHY: the application cannot resolve a single feature without one, so \
                        every observation above would be reading nothing.
                        HOW: return the constructed dispatcher once the merged catalog is \
                        judged usable.
                        """)
                .isNotNull();
    }

    // --- Oracle-side helpers ---

    private void declareVariant(String value, String className, boolean isPublic) {
        assertThat(declaredValues)
                .as("""
                        WHAT: '%s' is not among the values feature '%s' declares (%s), so this \
                        Given describes a variant the feature never names.
                        WHY: an undeclared variant value is refused by rules this scenario is \
                        not about, and the scenario would then observe that refusal instead of \
                        the placement promise it exists for.
                        HOW: implement a value the feature's Variant enum declares."""
                        .formatted(value, featureName, declaredValues))
                .contains(value);
        variantClassByValue.put(value, className);
        behaviourByValue.put(value, behaviourOf(className));
        if (isPublic) {
            publicVariants.add(className);
        }
        moduleSources.put(sourcePath(IMPL_PACKAGE, className),
                variantSource(className, value, isPublic));
    }

    private String dispatchResultFor(String value) {
        flags.put(flagKey, value);
        if (startupFailure != null) {
            return "startup was refused with " + describeFailure();
        }
        Class<?> featureType = compiler().loadIsolated(API_PACKAGE + "." + featureName);
        try {
            Object proxy = dispatcher.resolve(featureType);
            return String.valueOf(featureType.getMethod("execute").invoke(proxy));
        } catch (ReflectiveOperationException | RuntimeException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
    }

    private String describeFailure() {
        return startupFailure == null
                ? "nothing"
                : startupFailure.getClass().getName() + ": " + startupFailure.getMessage();
    }

    private IsolatedModuleCompiler compiler() {
        if (compiler == null) {
            compiler = new IsolatedModuleCompiler();
        }
        return compiler;
    }

    private static String behaviourOf(String className) {
        return "handled-by-" + className;
    }

    private static String sourcePath(String packageName, String className) {
        return packageName.replace('.', '/') + "/" + className + ".java";
    }

    private static List<String> splitValues(String values) {
        return java.util.Arrays.stream(values.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }

    /** Fixture fact: a feature interface published in this module's api package. */
    private static String featureSource(String feature, String flagKey, List<String> declared) {
        return """
                package %s;

                import com.flagzen.Feature;

                @Feature("%s")
                public interface %s {

                    String execute();

                    enum Variant {
                        %s
                    }
                }
                """.formatted(API_PACKAGE, flagKey, feature, String.join(",\n        ", declared));
    }

    /**
     * Fixture fact: a top-level variant class in this module's impl package — a
     * DIFFERENT package than the feature, inside the SAME module. Package-private
     * unless the scenario asked for a public one, and never nested: a nested class is
     * a different, separately refused shape.
     */
    private String variantSource(String className, String value, boolean isPublic) {
        return """
                package %s;

                import com.flagzen.Variant;
                import %s.%s;

                @Variant(value = "%s", of = %s.class)
                %sclass %s implements %s {

                    @Override
                    public String execute() {
                        return "%s";
                    }
                }
                """.formatted(IMPL_PACKAGE, API_PACKAGE, featureName, value, featureName,
                        isPublic ? "public " : "", className, featureName, behaviourOf(className));
    }
}
