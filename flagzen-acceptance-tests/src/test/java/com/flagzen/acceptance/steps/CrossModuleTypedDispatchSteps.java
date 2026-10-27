package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.FlagZenException;
import com.flagzen.acceptance.crossmodule.api.CrossModuleBetaGate;
import com.flagzen.acceptance.crossmodule.api.CrossModuleDiscount;
import com.flagzen.acceptance.crossmodule.api.CrossModuleQuota;
import com.flagzen.acceptance.crossmodule.api.CrossModuleRetries;
import com.flagzen.processor.FlagZenProcessor;
import com.flagzen.spi.FlagProvider;
import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import io.cucumber.java.After;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import javax.tools.Diagnostic;
import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static com.google.testing.compile.Compiler.javac;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for typed cross-module variant dispatch: an int-, long-, boolean- or
 * double-valued {@code @Feature} compiled in one module reaching a {@code @Variant}
 * compiled in another, and the refusal of a contributed key the feature's declared value
 * type cannot hold.
 *
 * <p>Composed through the public consumer surface only --
 * {@link FlagZen#dispatcher(java.util.function.Consumer)} plus a step-local
 * {@link FlagProvider} written against the published SPI, and for the compile-time
 * observation the real {@link FlagZenProcessor} on a real javac run. No
 * {@code com.flagzen.internal} type is named here.
 *
 * <p>Two substrates, chosen per observation and never mixed:
 *
 * <ul>
 *   <li>the permanently installed fixture pair (fixtures-api, fixtures-impl-a) for the
 *       typed dispatch guards, because those modules are genuinely separate Gradle
 *       subprojects;</li>
 *   <li>fixture modules compiled per scenario by {@link IsolatedModuleCompiler} for the
 *       sugar and the refusals, because a refusal is global to the catalog and a
 *       permanently installed offender would refuse startup for every other scenario in
 *       this suite.</li>
 * </ul>
 */
public class CrossModuleTypedDispatchSteps {

    /** Package the per-scenario api editions are compiled into. */
    private static final String ISOLATED_API_PACKAGE = "com.flagzen.acceptance.crossmodule.typed.api";

    /** Package the per-scenario contributing modules are compiled into. */
    private static final String ISOLATED_IMPL_PACKAGE = "com.flagzen.acceptance.crossmodule.typed.impl";

    /** Class path the per-scenario compilations are run against, declared by the build. */
    private static final String COMPILER_CLASSPATH_PROPERTY = "flagzen.acceptance.compilerClasspath";

    /** The permanently installed typed feature interfaces, by the name the Gherkin uses. */
    private static final Map<String, Class<?>> INSTALLED_FEATURES = Map.of(
            "CrossModuleRetries", CrossModuleRetries.class,
            "CrossModuleQuota", CrossModuleQuota.class,
            "CrossModuleBetaGate", CrossModuleBetaGate.class,
            "CrossModuleDiscount", CrossModuleDiscount.class);

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();

    /**
     * Created on first use, never in a field initialiser: Cucumber instantiates every glue
     * class that declares a hook for EVERY scenario in the suite, and this oracle's
     * declared-input checks and work directory must only be exercised by its own scenarios.
     */
    private IsolatedModuleCompiler compiler;

    private Class<?> featureClass;
    private String flagKey;

    /** Fully qualified name of the per-scenario feature interface this oracle compiled. */
    private String featureClassName;

    /** Class output of the api edition the application itself runs against. */
    private Path currentApiClasses;

    /**
     * Class output of an earlier api edition, deliberately NOT exposed at runtime: that
     * skew is what lets a generated contribution carry a key the declared type cannot hold.
     */
    private Path earlierApiClasses;

    /** Class output directories of the contributing modules this scenario compiled. */
    private final List<Path> contributorClasspath = new ArrayList<>();

    private FeatureDispatcher dispatcher;
    private String handledBy;
    private Exception caughtException;
    private Compilation contributingCompilation;

    @After
    public void restoreContextClassLoader() {
        if (compiler != null) {
            compiler.close();
        }
    }

    // --- Typed dispatch guards, over the permanently installed fixture modules ---

    @Given("the {word} feature {string} is published by its own module with flag key {string}")
    public void theTypedFeatureIsPublishedByItsOwnModule(String type, String featureName, String key) {
        this.flagKey = key;
        if (!INSTALLED_FEATURES.containsKey(featureName)) {
            // A feature this oracle compiles itself, into a fixture module of its own that
            // contains no @Variant source at all -- the sugar observation needs its
            // contributors kept off the permanent classpath, because a variant map this
            // oracle expects to be EMPTY today must not be filled by an installed fixture.
            this.featureClass = null;
            this.currentApiClasses = compileApiEdition("api-current", featureName, "FeatureType." + type);
            return;
        }
        this.featureClass = INSTALLED_FEATURES.get(featureName);
        assertThat(featureClass.getName())
                .as("""
                        WHAT: the %s feature fixture is not the one this oracle was written \
                        against.
                        WHY: the promise is that a TYPED feature compiled in its OWN module \
                        dispatches to a variant from another module; a feature loaded from \
                        the acceptance module itself would prove nothing about module \
                        boundaries.
                        HOW: keep the @Feature interface in \
                        flagzen-acceptance-tests/fixtures-api under \
                        com.flagzen.acceptance.crossmodule.api."""
                        .formatted(type))
                .isEqualTo("com.flagzen.acceptance.crossmodule.api." + featureName);
    }

    @And("the variant {string} for {word} value {string} is compiled in a separate module")
    public void theVariantForTypedValueIsCompiledInASeparateModule(String variantName, String type, String value) {
        String featureSource = codeSourceOf(featureClass);
        String variantSource = codeSourceOf(installedVariantClass(variantName));
        assertThat(variantSource)
                .as("""
                        WHAT: the variant %s and its %s feature %s were loaded from the same \
                        compilation output (%s).
                        WHY: this oracle only observes cross-module dispatch if the two are \
                        genuinely separate modules; a same-module typed variant is baked \
                        into the feature's own proxy and would make this scenario pass \
                        without the contribution mechanism carrying typed keys at all.
                        HOW: keep the variant in \
                        flagzen-acceptance-tests/fixtures-impl-a, a Gradle subproject that \
                        depends on fixtures-api and is never merged into it."""
                        .formatted(variantName, type, featureClass.getSimpleName(), featureSource))
                .isNotEqualTo(featureSource);
    }

    @And("the typed flag provider returns {string} for {string}")
    public void theTypedFlagProviderReturnsFor(String flagValue, String key) {
        flags.put(key, flagValue);
        dispatcher = FlagZen.dispatcher(config -> config.provider(stepLocalProvider()));
    }

    @When("the developer resolves the {word} feature {string} through the cross-module dispatcher")
    public void theDeveloperResolvesTheTypedFeature(String type, String featureName) {
        invokeHandledBy(featureClass);
    }

    // --- Boolean sugar, over fixture modules this scenario compiles ---

    @And("the module {string} contributes the variant {string} for the true case using the when-true sugar")
    public void theModuleContributesTheTrueCaseWithSugar(String module, String variantClass) {
        compileSugarContributor(module, variantClass, "WhenTrue");
    }

    @And("the module {string} contributes the variant {string} for the false case using the when-false sugar")
    public void theModuleContributesTheFalseCaseWithSugar(String module, String variantClass) {
        compileSugarContributor(module, variantClass, "WhenFalse");
    }

    @When("the typed application starts over those modules and the flag reads {string}")
    public void theTypedApplicationStartsOverThoseModulesAndTheFlagReads(String flagValue) {
        flags.put(flagKey, flagValue);
        startApplication();
        if (caughtException == null) {
            invokeHandledBy(featureClass);
        }
    }

    // --- Contributed keys the declared value type cannot hold ---

    @Given("the {word} feature {string} is published with flag key {string}")
    public void theTypedFeatureIsPublishedWithFlagKey(String type, String featureName, String key) {
        this.flagKey = key;
        this.currentApiClasses = compileApiEdition("api-current", featureName, "FeatureType." + type);
    }

    @And("an earlier edition of {string} dispatched on string values")
    public void anEarlierEditionDispatchedOnStringValues(String featureName) {
        // Compiled, then left OFF the runtime class path: the application runs against the
        // typed edition while the contributing module was built against this one. No
        // compile-time check in any module can see that composition, which is why this
        // observation stays valid even after the compile-time mismatch diagnostic ships.
        this.earlierApiClasses = compileApiEdition("api-earlier", featureName, "FeatureType.STRING");
    }

    @And("the module {string} contributes the variant {string} for the key {string} of the edition it was compiled against")
    public void theModuleContributesTheVariantForTheKeyOfItsOwnEdition(String module, String variantClass, String key) {
        assertThat(earlierApiClasses)
                .as("""
                        WHAT: no earlier api edition was compiled, so there is nothing \
                        declaring a string-valued '%s' for this module to compile against.
                        WHY: without the edition skew the contributing module would not \
                        compile, and a compilation failure is a BROKEN substrate, never a \
                        product observation.
                        HOW: precede this step with the earlier-edition Given."""
                        .formatted(key))
                .isNotNull();
        String source = """
                package %s;
                import com.flagzen.Variant;
                import %s.%s;
                @Variant(value = "%s", of = %s.class)
                public class %s implements %s {
                    @Override public String handledBy() { return "%s"; }
                }
                """.formatted(ISOLATED_IMPL_PACKAGE, ISOLATED_API_PACKAGE, featureSimpleName(),
                key, featureSimpleName(), variantClass, featureSimpleName(), variantClass);
        contributorClasspath.add(compiler().compile(module,
                Map.of(sourcePath(ISOLATED_IMPL_PACKAGE, variantClass), source),
                List.of(earlierApiClasses)));
    }

    @When("the typed application starts with that module on its classpath")
    public void theTypedApplicationStartsWithThatModuleOnItsClasspath() {
        startApplication();
    }

    @Then("typed startup is refused before any feature proxy exists")
    public void typedStartupIsRefusedBeforeAnyFeatureProxyExists() {
        assertThat(caughtException)
                .as("""
                        WHAT: startup completed and handed back %s instead of refusing a \
                        contributed key the feature's declared value type cannot hold.
                        WHY: the merged variant map is keyed by strings and then parsed into \
                        the declared type inside the feature's own generated proxy factory. \
                        A key that is not the canonical form of a value of that type is \
                        decidable the moment the catalog is assembled -- from the \
                        contribution and the feature's declared type alone -- and admitting \
                        it is never harmless: it either crashes the proxy factory with a \
                        NumberFormatException that names no module, or binds the variant to \
                        a value nobody wrote, or collides with another key that parses to \
                        the same value and lets insertion order decide which class serves \
                        it.
                        HOW: before the merged map leaves the catalog, admit a key only when \
                        the canonical string form of its parsed value equals the key itself, \
                        and raise FlagZenException from the catalog before any proxy is \
                        created."""
                        .formatted(describeOutcome()))
                .isNotNull()
                .isInstanceOf(FlagZenException.class);
        assertThat(dispatcher)
                .as("""
                        WHAT: a dispatcher was handed to the application even though startup \
                        was refused.
                        WHY: a refusal that still yields a usable dispatcher is not a \
                        refusal; the application would run on a catalog already known to \
                        carry an unusable key.
                        HOW: let the FlagZenException propagate out of the dispatcher \
                        construction so no object is produced.""")
                .isNull();
    }

    @And("the typed refusal is not a number-format failure raised from inside generated code")
    public void theTypedRefusalIsNotANumberFormatFailure() {
        assertThat(caughtException)
                .as("""
                        WHAT: the failure is a NumberFormatException, not a startup refusal: \
                        %s
                        WHY: this is the discriminator between the promised behaviour and \
                        today's. The parse runs inside the feature's generated proxy \
                        factory, so its exception names the offending string and nothing \
                        else: not the feature, not the flag, not the module that contributed \
                        it. An operator meets it as an unexplained crash on first use of one \
                        feature.
                        HOW: decide key admission while the catalog is built, and refuse with \
                        a FlagZenException that names the feature, the flag, the contributing \
                        class and the key."""
                        .formatted(describeOutcome()))
                .isNotInstanceOf(NumberFormatException.class);
    }

    @And("the typed refusal names the key {string} and the canonical form {string} for flag {string}")
    public void theTypedRefusalNamesTheKeyAndItsCanonicalForm(String key, String canonical, String key2) {
        String message = refusalMessage();
        assertThat(message)
                .as("""
                        WHAT: the refusal does not name the rejected key '%s', its canonical \
                        form '%s' and the flag '%s'. It said:
                        %s
                        WHY: '%s' and '%s' differ by characters an operator reading a stack \
                        trace would not notice, and they denote the same parsed value. \
                        Naming both is what tells the operator the contribution is not \
                        wrong about WHICH value it serves, only about how it spells it.
                        HOW: report the contributed key and the canonical form of its parsed \
                        value side by side, with the flag key."""
                        .formatted(key, canonical, key2, message, key, canonical))
                .contains(key)
                .contains(canonical)
                .contains(key2);
    }

    @And("the typed refusal names the key {string} and the declared value type {string} for flag {string}")
    public void theTypedRefusalNamesTheKeyAndTheDeclaredType(String key, String declaredType, String key2) {
        String message = refusalMessage();
        assertThat(message)
                .as("""
                        WHAT: the refusal does not name the rejected key '%s', the feature's \
                        declared value type '%s' and the flag '%s'. It said:
                        %s
                        WHY: the declared type is the POPULATION the key was judged against. \
                        Without it the operator cannot tell a mis-spelled value from a \
                        module compiled against an edition where the flag had a different \
                        type, and those have opposite fixes.
                        HOW: report the feature's declared value type alongside the rejected \
                        key."""
                        .formatted(key, declaredType, key2, message))
                .contains(key)
                .contains(declaredType)
                .contains(key2);
    }

    @And("the typed refusal names the contributing class {string}")
    public void theTypedRefusalNamesTheContributingClass(String variantClass) {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not name the contributing class %s. It said:
                        %s
                        WHY: the key alone does not locate the defect -- the operator needs \
                        the class, and therefore the module, that contributed it.
                        HOW: name the contributing class in the refusal."""
                        .formatted(variantClass, refusalMessage()))
                .contains(variantClass);
    }

    @And("the typed refusal tells the operator to contribute the canonical form of the value")
    public void theTypedRefusalTellsTheOperatorToContributeTheCanonicalForm() {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not tell the operator what to do about the \
                        rejected key. It said:
                        %s
                        WHY: a refusal that states only what went wrong leaves the operator \
                        to infer the remedy, and for a hand-written contribution the remedy \
                        is a specific one: build the key from the canonical form of the \
                        typed value rather than writing the string by hand.
                        HOW: state the remedy -- contribute the canonical form of the value \
                        for the feature's declared type, which VariantKey derives."""
                        .formatted(refusalMessage()))
                .containsIgnoringCase("canonical");
    }

    @Then("typed startup completes and hands the application a dispatcher")
    public void typedStartupCompletesAndHandsTheApplicationADispatcher() {
        assertThat(caughtException)
                .as("""
                        WHAT: startup was refused for a classpath whose only contributed key \
                        IS the canonical form of a value of the feature's declared type: %s
                        WHY: this is the discriminator that keeps the guard honest. A guard \
                        that refused every key reaching it by this route would make the \
                        refusal observations above pass while breaking every legitimate \
                        cross-module contribution -- and refusal and incapacity would be \
                        indistinguishable.
                        HOW: admit a key whose canonical string form equals the key itself, \
                        and refuse only the others."""
                        .formatted(describeOutcome()))
                .isNull();
        assertThat(dispatcher)
                .as("""
                        WHAT: startup raised nothing but produced no dispatcher either.
                        WHY: the application cannot resolve a feature without one, so a \
                        silent absence is as unusable as a refusal, and harder to diagnose.
                        HOW: return the dispatcher built over the assembled catalog.""")
                .isNotNull();
    }

    @And("the admitted variant {string} handles the typed call for flag value {string}")
    public void theAdmittedVariantHandlesTheTypedCallForFlagValue(String variantClass, String flagValue) {
        flags.put(flagKey, flagValue);
        invokeHandledBy(featureClass);
        assertThat(handledBy)
                .as("""
                        WHAT: the call on the typed feature was not handled by %s; the \
                        dispatch %s.
                        WHY: admitting a canonical contributed key has to mean the variant is \
                        REACHABLE, not merely that startup stayed quiet. A catalog that \
                        admits the key and then drops it on the way to the typed map leaves \
                        the module that wrote the variant with no signal at all.
                        HOW: carry every admitted key into the merged map the feature's proxy \
                        factory converts into its typed map."""
                        .formatted(variantClass, describeOutcome()))
                .isEqualTo(variantClass);
    }

    // --- The contributing module's own compilation ---

    @Given("the {word} feature {string} is published with flag key {string} in a module of its own")
    public void theTypedFeatureIsPublishedInAModuleOfItsOwn(String type, String featureName, String key) {
        this.flagKey = key;
        this.currentApiClasses = compileApiEdition("api-compiled", featureName, "FeatureType." + type);
    }

    @When("another module compiles the variant {string} declaring a string value for that feature")
    public void anotherModuleCompilesTheVariantDeclaringAStringValue(String variantClass) {
        // The real processor, on a real javac run, against the feature's COMPILED api only:
        // the contributing module never sees the @Feature source, which is the whole
        // compilation shape this observation is about.
        List<File> classpath = new ArrayList<>(declaredCompilerClasspath());
        classpath.add(currentApiClasses.toFile());
        contributingCompilation = javac()
                .withProcessors(new FlagZenProcessor())
                .withClasspath(classpath)
                .withOptions("-proc:full")
                .compile(JavaFileObjects.forSourceString(ISOLATED_IMPL_PACKAGE + "." + variantClass, """
                        package %s;
                        import com.flagzen.Variant;
                        import %s.%s;
                        @Variant(value = "PREMIUM", of = %s.class)
                        public class %s implements %s {
                            @Override public String handledBy() { return "%s"; }
                        }
                        """.formatted(ISOLATED_IMPL_PACKAGE, ISOLATED_API_PACKAGE, featureSimpleName(),
                        featureSimpleName(), variantClass, featureSimpleName(), variantClass)));
    }

    @Then("that module's build fails on the value-type mismatch")
    public void thatModulesBuildFailsOnTheValueTypeMismatch() {
        assertThat(contributingCompilation.status())
                .as("""
                        WHAT: the contributing module compiled successfully even though its \
                        @Variant declares a string value for a feature whose declared type \
                        is not STRING. Diagnostics: %s
                        WHY: the feature's own module already fails this exact mistake at \
                        compile time, and the target's declared type is readable from its \
                        compiled @Feature annotation, so the SAME diagnostic is available \
                        here. Without it the attribute mismatch is not merely unreported: \
                        the variant contributes nothing at all, so the author's class is \
                        silently absent from every dispatch and no run ever tells them.
                        HOW: resolve the target feature's declared type in the contribution \
                        pass and run the existing value-type mismatch check against it."""
                        .formatted(renderDiagnostics()))
                .isEqualTo(Compilation.Status.FAILURE);
    }

    @And("the mismatch error names the variant {string} and the attribute {string}")
    public void theMismatchErrorNamesTheVariantAndTheAttribute(String variantClass, String attribute) {
        String errors = renderDiagnostics();
        assertThat(errors)
                .as("""
                        WHAT: the compilation error does not name both the variant %s and \
                        the attribute '%s' it should have used. It said:
                        %s
                        WHY: the author has to change one annotation attribute on one class; \
                        an error naming neither leaves them to work out which of the two \
                        declarations -- the feature's type or the variant's attribute -- is \
                        the one they meant.
                        HOW: report the same message the feature's own module reports for \
                        this mistake, which already names the variant, the flag, the \
                        declared type and the attribute to use."""
                        .formatted(variantClass, attribute, errors))
                .contains(variantClass)
                .contains(attribute);
    }

    // --- Shared observation of which variant handled the call ---

    @Then("the {string} variant handles the typed cross-module call")
    public void theVariantHandlesTheTypedCrossModuleCall(String variantName) {
        assertThat(handledBy)
                .as("""
                        WHAT: the call on %s was not handled by %s; the dispatch %s.
                        WHY: a @Variant compiled in another module must reach the TYPED \
                        variant map the feature's own proxy dispatches on. If it does not, \
                        the feature's own module generated an empty variant map and the \
                        contributing module announced nothing -- so the variant is \
                        unreachable for every consumer, and typing a feature silently costs \
                        the author cross-module extension.
                        HOW: announce every variant of a typed feature from its own module \
                        as a VariantContribution keyed by the canonical form of its declared \
                        value, including the when-true and when-false sugar, and merge those \
                        keys into the map the proxy factory converts into the typed one."""
                        .formatted(featureClass == null ? "the typed feature" : featureClass.getSimpleName(),
                                variantName, describeOutcome()))
                .isEqualTo(variantName);
    }

    // --- Helpers ---

    private void compileSugarContributor(String module, String variantClass, String sugarAnnotation) {
        String source = """
                package %s;
                import com.flagzen.%s;
                import %s.%s;
                @%s(of = %s.class)
                public class %s implements %s {
                    @Override public String handledBy() { return "%s"; }
                }
                """.formatted(ISOLATED_IMPL_PACKAGE, sugarAnnotation, ISOLATED_API_PACKAGE,
                featureSimpleName(), sugarAnnotation, featureSimpleName(), variantClass,
                featureSimpleName(), variantClass);
        contributorClasspath.add(compiler().compile(module + "-" + variantClass,
                Map.of(sourcePath(ISOLATED_IMPL_PACKAGE, variantClass), source),
                List.of(currentApiClasses)));
    }

    /**
     * Compiles one edition of a per-scenario feature interface with the real processor.
     *
     * @param moduleName  directory-safe name of the fixture module
     * @param featureName simple name of the feature interface
     * @param featureType the {@code FeatureType} expression its @Feature declares
     * @return the class output directory of the compiled edition
     */
    private Path compileApiEdition(String moduleName, String featureName, String featureType) {
        String source = """
                package %s;
                import com.flagzen.Feature;
                import com.flagzen.FeatureType;
                @Feature(value = "%s", type = %s)
                public interface %s {
                    String handledBy();
                }
                """.formatted(ISOLATED_API_PACKAGE, flagKey, featureType, featureName);
        Path classes = compiler().compile(moduleName,
                Map.of(sourcePath(ISOLATED_API_PACKAGE, featureName), source), List.of());
        if (!"api-earlier".equals(moduleName)) {
            this.featureClassName = ISOLATED_API_PACKAGE + "." + featureName;
        }
        return classes;
    }

    private String featureSimpleName() {
        return featureClassName.substring(featureClassName.lastIndexOf('.') + 1);
    }

    /**
     * Starts the application through its public entry point over the api edition plus the
     * contributing modules this scenario compiled. The Then steps, not this helper,
     * discriminate a refusal from a successful start.
     */
    private void startApplication() {
        List<Path> classpath = new ArrayList<>(List.of(currentApiClasses));
        classpath.addAll(contributorClasspath);
        compiler().installAsContextClassLoader(List.copyOf(classpath));
        dispatcher = null;
        caughtException = null;
        handledBy = null;
        try {
            dispatcher = FlagZen.dispatcher(config -> config.provider(stepLocalProvider()));
            this.featureClass = compiler().loadIsolated(featureClassName);
        } catch (Exception e) {
            caughtException = e;
        }
    }

    /**
     * Resolves the feature through the public dispatcher and records which variant class
     * handled the call, or the failure that replaced it.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void invokeHandledBy(Class<?> feature) {
        handledBy = null;
        caughtException = null;
        try {
            Object proxy = dispatcher.resolve((Class) feature);
            handledBy = (String) feature.getMethod("handledBy").invoke(proxy);
        } catch (InvocationTargetException e) {
            caughtException = e.getTargetException() instanceof Exception cause
                    ? cause
                    : new IllegalStateException(e.getTargetException());
        } catch (Exception e) {
            caughtException = e;
        }
    }

    private FlagProvider stepLocalProvider() {
        return key -> Optional.ofNullable(flags.get(key));
    }

    private String refusalMessage() {
        assertThat(caughtException)
                .as("""
                        WHAT: this scenario recorded no refusal, so there is no message to \
                        read.
                        WHY: the message assertions describe a refusal that did not happen; \
                        reporting them as wording defects would send the reader after the \
                        wrong cause.
                        HOW: read the preceding refusal observation first -- it states what \
                        happened instead.""")
                .isNotNull();
        return caughtException.getMessage();
    }

    private String describeOutcome() {
        if (caughtException != null) {
            return "failed with " + caughtException.getClass().getName()
                    + ": " + caughtException.getMessage();
        }
        if (handledBy != null) {
            return "was handled by '" + handledBy + "'";
        }
        if (dispatcher != null) {
            return "produced a usable dispatcher over the assembled catalog";
        }
        return "produced no observation at all";
    }

    private String renderDiagnostics() {
        StringBuilder rendered = new StringBuilder();
        contributingCompilation.diagnostics().forEach(diagnostic -> rendered
                .append(diagnostic.getKind())
                .append(": ")
                .append(diagnostic.getMessage(null))
                .append('\n'));
        if (contributingCompilation.diagnostics().stream()
                .noneMatch(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)) {
            rendered.append("(no error diagnostic was reported)");
        }
        return rendered.toString();
    }

    private List<File> declaredCompilerClasspath() {
        String declared = System.getProperty(COMPILER_CLASSPATH_PROPERTY);
        assertThat(declared)
                .as("""
                        WHAT: the declared input system property '%s' is absent from this \
                        test JVM.
                        WHY: this oracle compiles a contributing module of its own, and the \
                        class path must be DECLARED by the build. Reading java.class.path \
                        instead would be an ambient read that silently breaks when Gradle \
                        shortens the worker class path to a manifest-only jar.
                        HOW: set '%s' as a systemProperty on the Test task in \
                        flagzen-acceptance-tests/build.gradle.kts."""
                        .formatted(COMPILER_CLASSPATH_PROPERTY, COMPILER_CLASSPATH_PROPERTY))
                .isNotNull()
                .isNotBlank();
        List<File> entries = new ArrayList<>();
        for (String entry : declared.split(File.pathSeparator)) {
            entries.add(new File(entry));
        }
        return entries;
    }

    private IsolatedModuleCompiler compiler() {
        if (compiler == null) {
            compiler = new IsolatedModuleCompiler();
        }
        return compiler;
    }

    private static String sourcePath(String packageName, String simpleName) {
        return packageName.replace('.', '/') + "/" + simpleName + ".java";
    }

    private static Class<?> installedVariantClass(String variantName) {
        try {
            return Class.forName("com.flagzen.acceptance.crossmodule.impl." + variantName);
        } catch (ClassNotFoundException e) {
            throw new AssertionError("""
                    WHAT: the cross-module variant class %s is absent from the test runtime \
                    classpath.
                    WHY: without the contributing module on the classpath this oracle cannot \
                    observe typed cross-module dispatch at all, and the failure would say \
                    nothing about the product.
                    HOW: keep flagzen-acceptance-tests/fixtures-impl-a on the \
                    testImplementation classpath of flagzen-acceptance-tests."""
                    .formatted(variantName), e);
        }
    }

    private static String codeSourceOf(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation().toString();
    }
}
