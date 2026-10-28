package com.flagzen.acceptance.steps;

import com.flagzen.DefaultVariant;
import com.flagzen.FallbackStrategy;
import com.flagzen.Feature;
import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.FlagZenException;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout;
import com.flagzen.acceptance.crossmodule.api.CrossModuleFallback;
import com.flagzen.spi.FlagProvider;
import io.cucumber.java.After;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for the cross-module default variant: a {@code @DefaultVariant}
 * compiled in a module its feature's module cannot see, and the refusal raised when two
 * modules each claim to be one feature's default.
 *
 * <p>Composed through the public consumer surface only --
 * {@link FlagZen#dispatcher(java.util.function.Consumer)} plus a step-local
 * {@link FlagProvider} written against the published SPI. No {@code com.flagzen.internal}
 * type is named here: a developer reaches the merged default through the published entry
 * point or not at all.
 *
 * <p>The positive observation runs over the suite's real Gradle fixture modules
 * (fixtures-api publishes the feature, fixtures-impl-a contributes its default), because
 * only genuinely separate compilations prove the cross-module claim. The conflict
 * observation instead compiles its own modules per scenario
 * ({@link IsolatedModuleCompiler}): the refusal is global to the catalog, so a
 * permanently installed pair of competing defaults would refuse startup for every other
 * scenario in this suite.
 */
public class CrossModuleDefaultSteps {

    private static final String ISOLATED_API_PACKAGE = "com.flagzen.acceptance.crossmodule.defaults.api";
    private static final String ISOLATED_IMPL_ROOT = "com.flagzen.acceptance.crossmodule.defaults";

    /**
     * Created on first use, never in a field initialiser: Cucumber instantiates every
     * glue class that declares a hook for EVERY scenario in the suite, and this oracle's
     * declared-input checks and work directory must only be exercised by its own
     * scenarios.
     */
    private IsolatedModuleCompiler compiler;

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();

    /** Class output of the isolated api module the application runs against. */
    private final List<Path> apiClasspath = new ArrayList<>();

    /**
     * Class output directories of the default-contributing modules, in declaration
     * order. Kept apart from the api so one startup can expose them in the opposite
     * order: provider order is what the design forbids the refusal from depending on.
     */
    private final List<Path> contributorClasspath = new ArrayList<>();

    /** Every refusal message raised by this scenario, in the order startup raised them. */
    private final List<String> refusals = new ArrayList<>();

    /**
     * Simple name to fully-qualified name of every default variant this scenario
     * contributed. The Gherkin names a class by its simple name, while the design sorts
     * the refusal by the FULLY-QUALIFIED contributing class name; this map is what lets
     * the order observation assert the latter from the former.
     */
    private final Map<String, String> contributedDefaults = new LinkedHashMap<>();

    private String isolatedFeatureName;
    private String isolatedFlagKey;

    private FeatureDispatcher dispatcher;
    private Exception caughtException;
    private String callResult;

    @After
    public void restoreContextClassLoader() {
        if (compiler != null) {
            compiler.close();
        }
    }

    private IsolatedModuleCompiler compiler() {
        if (compiler == null) {
            compiler = new IsolatedModuleCompiler();
        }
        return compiler;
    }

    // ---------------------------------------------------------------------------------
    // A default contributed by another Gradle module answers for its feature
    // ---------------------------------------------------------------------------------

    @Given("the feature {string} is published by its own module with flag key {string} and no default of its own")
    public void theFeatureIsPublishedWithNoDefaultOfItsOwn(String featureName, String flagKey) {
        assertThat(CrossModuleFallback.class.getName())
                .as("""
                        WHAT: the cross-module fallback feature fixture is not the one this \
                        oracle was written against.
                        WHY: the promise is that a feature compiled in its OWN module, \
                        carrying no default of its own, is answered by a default from \
                        another module; a feature loaded from the acceptance module itself \
                        would prove nothing about module boundaries.
                        HOW: keep the @Feature interface in \
                        flagzen-acceptance-tests/fixtures-api under \
                        com.flagzen.acceptance.crossmodule.api.""")
                .isEqualTo("com.flagzen.acceptance.crossmodule.api.CrossModuleFallback");
    }

    @And("the default variant {string} for that feature is compiled in a separate module")
    public void theDefaultVariantIsCompiledInASeparateModule(String defaultClassName) {
        String featureSource = codeSourceOf(CrossModuleFallback.class);
        String defaultSource = codeSourceOf(crossModuleClass(defaultClassName));
        assertThat(defaultSource)
                .as("""
                        WHAT: the default variant %s and the feature CrossModuleFallback \
                        were loaded from the same compilation output (%s).
                        WHY: this oracle only observes a CROSS-MODULE default if the two are \
                        genuinely separate compilations. A default sitting in the feature's \
                        own module is already baked into that feature's metadata, and would \
                        make this scenario pass without any contribution mechanism existing.
                        HOW: keep the @DefaultVariant in \
                        flagzen-acceptance-tests/fixtures-impl-a, a Gradle subproject that \
                        depends on fixtures-api and is never merged into it."""
                        .formatted(defaultClassName, featureSource))
                .isNotEqualTo(featureSource);
    }

    @And("the fallback flag provider returns {string} for {string}")
    public void theFallbackFlagProviderReturnsFor(String flagValue, String flagKey) {
        flags.put(flagKey, flagValue);
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
    }

    @When("the developer resolves {string} through the fallback dispatcher")
    public void theDeveloperResolvesThroughTheFallbackDispatcher(String featureName) {
        try {
            CrossModuleFallback proxy = dispatcher.resolve(CrossModuleFallback.class);
            callResult = proxy.execute();
        } catch (Exception e) {
            // Captured so the Then step reports WHAT/WHY/HOW instead of a bare stack trace.
            caughtException = e;
        }
    }

    @Then("the contributed default {string} handles the fallback call")
    public void theContributedDefaultHandlesTheFallbackCall(String defaultClassName) {
        assertThat(callResult)
                .as("""
                        WHAT: the call on CrossModuleFallback was not handled by its \
                        cross-module default %s; the dispatch %s.
                        WHY: a @DefaultVariant compiled in another module must reach the \
                        feature's merged default slot. If it does not, the feature's own \
                        module baked no default and the contributing module announced \
                        nothing, so under a REQUIRED fallback every unclaimed flag value \
                        fails for a default that is present on the classpath and \
                        unreachable.
                        HOW: generate one DefaultVariantContribution per (@DefaultVariant \
                        class, target feature) pair in the default class's own package, \
                        register it in \
                        META-INF/services/com.flagzen.spi.DefaultVariantContribution, and \
                        hand the merged default to the proxy constructor instead of the \
                        feature's own baked default supplier."""
                        .formatted(defaultClassName, outcomeDescription()))
                .isEqualTo(defaultClassName);
    }

    @And("resolving {string}, which no module contributes a default for, with the unclaimed value {string} is still refused")
    public void resolvingAnotherFeatureWithTheUnclaimedValueIsStillRefused(String featureName, String flagValue) {
        assertNoFixtureDefaultTargets(CrossModuleCheckout.class);
        assertThat(CrossModuleCheckout.class.getAnnotation(Feature.class).fallback())
                .as("""
                        WHAT: the discriminator feature %s declares the NOOP fallback \
                        strategy, so an unclaimed value is silently ignored rather than \
                        refused.
                        WHY: this step reads a refusal as evidence that no default answered. \
                        Under NOOP there is no refusal to read whether a catch-all default \
                        exists or not, and the discriminator would pass for free.
                        HOW: keep the @Feature on \
                        com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout on a \
                        throwing fallback strategy."""
                        .formatted(featureName))
                .isNotEqualTo(FallbackStrategy.NOOP);
        flags.put("cross-module-checkout", flagValue);
        Exception refusal = null;
        String otherResult = null;
        try {
            otherResult = dispatcher.resolve(CrossModuleCheckout.class).execute();
        } catch (Exception e) {
            refusal = e;
        }
        assertThat(refusal)
                .as("""
                        WHAT: the unclaimed value '%s' of feature %s was served instead of \
                        refused; the dispatch returned '%s'.
                        WHY: this is the discriminator for the positive observation above. A \
                        merged default that was attached to the catalog as a catch-all, \
                        rather than to the one feature its contribution names, would also \
                        answer here -- and the two outcomes would be indistinguishable from \
                        a correct merge.
                        HOW: key every default contribution by the feature type it names, \
                        and leave a feature with no default claimant without one."""
                        .formatted(flagValue, featureName, otherResult))
                .isNotNull()
                .isInstanceOf(UnmatchedVariantException.class);
    }

    // ---------------------------------------------------------------------------------
    // Two modules claiming one feature's default
    // ---------------------------------------------------------------------------------

    @Given("the feature {string} is published with flag key {string} by a module that owns no default")
    public void theIsolatedFeatureIsPublished(String featureName, String flagKey) {
        this.isolatedFeatureName = featureName;
        this.isolatedFlagKey = flagKey;
        apiClasspath.add(compiler().compile("defaults-api",
                Map.of(ISOLATED_API_PACKAGE.replace('.', '/') + "/" + featureName + ".java",
                        isolatedFeatureSource(featureName, flagKey)),
                List.of()));
    }

    @And("the module {string} contributes the default variant {string} for that feature")
    public void theModuleContributesTheDefaultVariant(String module, String defaultClassName) {
        String packageName = ISOLATED_IMPL_ROOT + "." + module;
        contributedDefaults.put(defaultClassName, packageName + "." + defaultClassName);
        contributorClasspath.add(compiler().compile("defaults-impl-" + module,
                Map.of(packageName.replace('.', '/') + "/" + defaultClassName + ".java",
                        isolatedDefaultSource(packageName, defaultClassName)),
                List.of(apiClasspath.get(0))));
    }

    /**
     * Fixture fact for the single-compilation dispute: ONE javac run holding the
     * {@code @Feature} interface AND two {@code @DefaultVariant} classes naming it. This
     * is the shape measured today: the processor resolves the feature's default from an
     * unordered set, bakes whichever element comes first into that feature's own
     * metadata, and exits 0 with no diagnostic. Compiling the two defaults against a
     * separate api module would never reach that resolution, so the dispute has to be
     * declared inside one compilation for the refusal Then steps to observe the declared
     * behaviour change at all.
     *
     * @param featureName   simple name of the feature interface
     * @param flagKey       the feature's flag key
     * @param firstDefault  simple name of one default variant
     * @param secondDefault simple name of the other default variant
     */
    @Given("the feature {string} is published with flag key {string} together with two default variants {string} and {string} in one compilation")
    public void theFeatureIsPublishedWithTwoDefaultsInOneCompilation(
            String featureName, String flagKey, String firstDefault, String secondDefault) {
        this.isolatedFeatureName = featureName;
        this.isolatedFlagKey = flagKey;
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put(ISOLATED_API_PACKAGE.replace('.', '/') + "/" + featureName + ".java",
                isolatedFeatureSource(featureName, flagKey));
        for (String defaultClassName : List.of(firstDefault, secondDefault)) {
            contributedDefaults.put(defaultClassName, ISOLATED_API_PACKAGE + "." + defaultClassName);
            sources.put(ISOLATED_API_PACKAGE.replace('.', '/') + "/" + defaultClassName + ".java",
                    isolatedDefaultSource(ISOLATED_API_PACKAGE, defaultClassName));
        }
        apiClasspath.add(compiler().compile("defaults-single", sources, List.of()));
    }

    // ---------------------------------------------------------------------------------
    // A feature whose own module holds its default: the merge must not dispute with itself
    // ---------------------------------------------------------------------------------

    @Given("the feature {string} is published with flag key {string} together with its own default variant {string} in one module")
    public void theFeatureIsPublishedWithItsOwnDefaultInOneModule(
            String featureName, String flagKey, String defaultClassName) {
        this.isolatedFeatureName = featureName;
        this.isolatedFlagKey = flagKey;
        contributedDefaults.put(defaultClassName, ISOLATED_API_PACKAGE + "." + defaultClassName);
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put(ISOLATED_API_PACKAGE.replace('.', '/') + "/" + featureName + ".java",
                isolatedFeatureSource(featureName, flagKey));
        sources.put(ISOLATED_API_PACKAGE.replace('.', '/') + "/" + defaultClassName + ".java",
                isolatedDefaultSource(ISOLATED_API_PACKAGE, defaultClassName));
        apiClasspath.add(compiler().compile("defaults-local", sources, List.of()));
    }

    @When("the application starts with that single module on its classpath")
    public void theApplicationStartsWithThatSingleModule() {
        // POPULATION of default claimants on this classpath: the feature's own baked
        // metadata default plus one contribution per @DefaultVariant class its module
        // compiled. With one such class the claimants name ONE class and the build is
        // correct, which only name-keyed merging preserves; with two they name two, and
        // that is the dispute the refusal must report.
        startApplicationWith(List.of());
    }

    @When("the application starts with those default-contributing modules on its classpath")
    public void theApplicationStartsWithThoseDefaultContributingModules() {
        startApplicationWith(contributorClasspath);
    }

    @When("the application starts again with those default-contributing modules in the opposite classpath order")
    public void theApplicationStartsAgainInTheOppositeClasspathOrder() {
        assertThat(contributorClasspath)
                .as("""
                        WHAT: this scenario exposed %d default-contributing module(s), so \
                        there is no second order to read the classpath in.
                        WHY: the permuted run is what makes the determinism claim \
                        falsifiable; with fewer than two contributors it would observe \
                        nothing.
                        HOW: contribute at least two default variants before this step."""
                        .formatted(contributorClasspath.size()))
                .hasSizeGreaterThan(1);
        List<Path> reversed = new ArrayList<>(contributorClasspath);
        Collections.reverse(reversed);
        startApplicationWith(reversed);
    }

    /**
     * Starts the application through its public entry point over the isolated api module
     * plus the default-contributing modules in the given order. The Then steps, not this
     * helper, discriminate a refusal from a successful start.
     *
     * @param contributorOrder class output directories of the contributing modules, in
     *                         the order startup discovery should read them
     */
    private void startApplicationWith(List<Path> contributorOrder) {
        flags.put(isolatedFlagKey, "UNCLAIMED");
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        List<Path> classpath = new ArrayList<>(apiClasspath);
        classpath.addAll(contributorOrder);
        compiler().installAsContextClassLoader(List.copyOf(classpath));
        dispatcher = null;
        caughtException = null;
        try {
            dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        } catch (Exception e) {
            caughtException = e;
            refusals.add(e.getMessage());
        }
    }

    @Then("startup is refused before any default is chosen")
    public void startupIsRefusedBeforeAnyDefaultIsChosen() {
        assertThat(caughtException)
                .as("""
                        WHAT: startup completed and handed back %s instead of refusing a \
                        classpath on which two modules each claim to be one feature's \
                        default.
                        WHY: which of the two defaults answers is decided by the order \
                        ServiceLoader happens to read the classpath in, which is \
                        unspecified across environments. Admitting the classpath therefore \
                        serves one module's fallback in one environment and the other \
                        module's in the next, with nothing in either run saying so.
                        HOW: collect every claimant of a feature's default slot while the \
                        catalog is built, deduplicate them by contributing class name, and \
                        raise FlagZenException before any proxy is created when two \
                        distinct names remain."""
                        .formatted(describeOutcome()))
                .isNotNull()
                .isInstanceOf(FlagZenException.class);
        assertThat(caughtException)
                .as("""
                        WHAT: the failure is an UnmatchedVariantException -- a per-dispatch \
                        symptom -- not a startup refusal: %s
                        WHY: a conflict that surfaces only when some flag value is \
                        dispatched names the flag value, not the modules that disagree, and \
                        arrives after the application is already serving.
                        HOW: decide the default slot while the catalog is built, not on the \
                        dispatch path."""
                        .formatted(caughtException.getMessage()))
                .isNotInstanceOf(UnmatchedVariantException.class);
        assertThat(dispatcher)
                .as("""
                        WHAT: a dispatcher was handed to the application even though startup \
                        was refused.
                        WHY: a refusal that still yields a usable dispatcher is not a \
                        refusal; the application would run on a catalog already known to be \
                        ambiguous about its fallback.
                        HOW: let the FlagZenException propagate out of the dispatcher \
                        construction so no object is produced.""")
                .isNull();
    }

    @And("the default refusal names the feature {string}")
    public void theDefaultRefusalNamesTheFeature(String featureName) {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not name the feature '%s' whose default slot \
                        is disputed. It said:
                        %s
                        WHY: the operator has to find the defect in a classpath of many \
                        modules; a refusal that withholds which feature's fallback is \
                        disputed cannot be acted on.
                        HOW: name the feature type in the refusal."""
                        .formatted(featureName, refusalMessage()))
                .contains(featureName);
    }

    @And("the default refusal names the contributing default classes {string} and {string}, in ascending order")
    public void theDefaultRefusalNamesBothContributingClasses(String simpleFirst, String simpleSecond) {
        // The design sorts by the FULLY-QUALIFIED contributing class name, so that is the
        // key this step asserts. The Gherkin's two names are chosen so their simple-name
        // order differs from their qualified order, which is what makes the assertion
        // discriminate the declared sort key from a simple-name sort.
        String first = qualifiedDefault(simpleFirst);
        String second = qualifiedDefault(simpleSecond);
        List<String> ascending = new ArrayList<>(List.of(first, second));
        ascending.sort(null);
        String message = refusalMessage();
        assertThat(message)
                .as("""
                        WHAT: the refusal does not name both classes claiming the default \
                        slot (%s and %s). It said:
                        %s
                        WHY: naming only one leaves the operator to guess which of the two \
                        modules to change; naming both is the whole remedy.
                        HOW: carry the full set of claiming default class names into the \
                        refusal, sorted, so the message is byte-identical whatever order the \
                        classpath is read in."""
                        .formatted(first, second, message))
                .contains(first)
                .contains(second);
        assertThat(message.indexOf(ascending.get(0)))
                .as("""
                        WHAT: the two claiming default classes are not named in ascending \
                        order (%s before %s). It said:
                        %s
                        WHY: discovery order is classpath-dependent and unspecified, so an \
                        order that follows it makes the refusal differ between environments \
                        and between runs on one machine.
                        HOW: sort the claiming default class names by their fully-qualified \
                        name before rendering them."""
                        .formatted(ascending.get(0), ascending.get(1), message))
                .isLessThan(message.indexOf(ascending.get(1)));
    }

    @And("the default refusal tells the operator that one feature can have only one default, and how to fix it")
    public void theDefaultRefusalTellsTheOperatorWhyAndHow() {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not state why two defaults cannot both stand, \
                        or what to do about it. It said:
                        %s
                        WHY: a refusal that states only what was found leaves the operator \
                        to infer both the rule and the remedy, and the remedy here means \
                        editing a module the operator may not own.
                        HOW: state the rule and the remedy as phrases the operator can act \
                        on, not as bare words: 'can have only one default' and 'remove the \
                        @DefaultVariant from all but one module'."""
                        .formatted(refusalMessage()))
                // Discriminating multi-word phrases: single words such as "default" or
                // "remove" occur throughout ordinary diagnostic prose and would pass on a
                // message that states neither the rule nor the remedy.
                .containsIgnoringCase("can have only one default")
                .containsIgnoringCase("remove the @DefaultVariant from all but one module");
    }

    @And("both default refusals are the same message, byte for byte")
    public void bothDefaultRefusalsAreTheSameMessage() {
        // POPULATION of this comparison: the refusals this scenario's two startups raised
        // -- the declared order and its reverse permutation, nothing else.
        assertThat(refusals)
                .as("""
                        WHAT: this scenario raised %d refusal(s), not the two the \
                        determinism comparison needs.
                        WHY: the two runs differ only in the order the contributing modules \
                        are read; without both there is nothing to compare and the \
                        order-independence claim is unobserved.
                        HOW: let both startups refuse, then compare their messages."""
                        .formatted(refusals.size()))
                .hasSize(2);
        assertThat(refusals.get(1))
                .as("""
                        WHAT: the refusal changed when the two contributing modules were \
                        read in the opposite order.
                        Declared order said:
                        %s
                        Reversed order said:
                        %s
                        WHY: this is the falsifier for order-independence. ServiceLoader \
                        provider order follows the classpath and is unspecified across \
                        environments, so a refusal rendered in discovery order gives two \
                        operators on one defect two different messages -- and makes the \
                        message unusable as a fixed, searchable diagnostic.
                        HOW: collect the default claimants into a set keyed by contributing \
                        class name and render them sorted, so the refusal is a function of \
                        the classpath's CONTENT and never of its order."""
                        .formatted(refusals.get(0), refusals.get(1)))
                .isEqualTo(refusals.get(0));
    }

    // ---------------------------------------------------------------------------------
    // One module claiming the default slot: the discriminator for the refusal's silence
    // ---------------------------------------------------------------------------------

    @Then("startup completes and hands the application a dispatcher for the contributed default")
    public void startupCompletesAndHandsADispatcher() {
        assertThat(caughtException)
                .as("""
                        WHAT: startup was refused for a classpath on which exactly one \
                        module claims the feature's default: %s
                        WHY: the rule must refuse exactly a DISPUTED default slot. One that \
                        also refuses a single claimant would break every module that \
                        contributes a default correctly.
                        HOW: refuse only when two or more DISTINCT contributing class names \
                        claim one feature's default slot."""
                        .formatted(caughtException == null ? "" : caughtException.getMessage()))
                .isNull();
        assertThat(dispatcher)
                .as("""
                        WHAT: startup returned no dispatcher for a classpath with a single \
                        default claimant.
                        WHY: the application cannot resolve a single feature without it.
                        HOW: return the constructed dispatcher when the default slot has one \
                        claimant.""")
                .isNotNull();
    }

    @And("the contributed default {string} answers the unclaimed value {string} of flag {string}")
    public void theContributedDefaultAnswersTheUnclaimedValue(String defaultClassName, String flagValue, String flagKey) {
        flags.put(flagKey, flagValue);
        Class<?> featureType = compiler().loadIsolated(ISOLATED_API_PACKAGE + "." + isolatedFeatureName);
        try {
            Object proxy = dispatcher.resolve(featureType);
            callResult = String.valueOf(featureType.getMethod("execute").invoke(proxy));
        } catch (ReflectiveOperationException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            callResult = cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
        // The discriminator that makes the conflict scenario's silence meaningful: this
        // observation proves the merge actually READS the default contributions on this
        // classpath. Without it, an implementation that never looked at them at all would
        // satisfy "no refusal here" exactly as well as a correct one.
        assertThat(callResult)
                .as("""
                        WHAT: the single contributed default %s did not answer the unclaimed \
                        value '%s' of flag '%s'; the dispatch produced '%s'.
                        WHY: this observation distinguishes "the merge read this classpath \
                        and found one default" from "the merge never read it at all". Both \
                        leave the conflict scenario's refusal silent here, and only one of \
                        them is correct.
                        HOW: admit a single default claimant into the feature's merged \
                        default slot and hand it to the proxy constructor; the conflict rule \
                        adds a refusal and removes no default."""
                        .formatted(defaultClassName, flagValue, flagKey, callResult))
                .isEqualTo(defaultClassName);
    }

    // ---------------------------------------------------------------------------------
    // Fixture facts and helpers
    // ---------------------------------------------------------------------------------

    /**
     * Fixture fact: a feature interface published by a module that owns no default of its
     * own. REQUIRED fallback, so an unclaimed flag value must reach the contributed
     * default or fail loudly. No {@code Variant} enum is declared: the default slot, not
     * coverage of declared values, is what this oracle observes.
     */
    private String isolatedFeatureSource(String featureName, String flagKey) {
        return """
                package %s;

                import com.flagzen.FallbackStrategy;
                import com.flagzen.Feature;

                @Feature(value = "%s", fallback = FallbackStrategy.REQUIRED)
                public interface %s {

                    String execute();
                }
                """.formatted(ISOLATED_API_PACKAGE, flagKey, featureName);
    }

    /** Fixture fact: a default variant compiled in a module the feature cannot see. */
    private String isolatedDefaultSource(String packageName, String defaultClassName) {
        return """
                package %s;

                import com.flagzen.DefaultVariant;
                import %s.%s;

                @DefaultVariant(of = %s.class)
                public class %s implements %s {

                    @Override
                    public String execute() {
                        return "%s";
                    }
                }
                """.formatted(packageName, ISOLATED_API_PACKAGE, isolatedFeatureName,
                        isolatedFeatureName, defaultClassName, isolatedFeatureName, defaultClassName);
    }

    /**
     * Resolves a Gherkin-named default class to the fully-qualified name this scenario
     * compiled it under.
     *
     * @param simpleName the simple class name named by the scenario
     * @return its fully-qualified name
     */
    private String qualifiedDefault(String simpleName) {
        String qualified = contributedDefaults.get(simpleName);
        if (qualified == null) {
            throw new AssertionError("""
                    WHAT: this scenario never contributed a default variant named %s; it \
                    contributed %s.
                    WHY: this is a failure of the oracle's own fixture substrate, not an \
                    observation about the product -- no verdict may be read from it.
                    HOW: name in the Then step a default class the Given steps actually \
                    contributed."""
                    .formatted(simpleName, contributedDefaults.keySet()));
        }
        return qualified;
    }

    /**
     * Declares, rather than inherits, the precondition the absence discriminator rests on:
     * no {@code @DefaultVariant} anywhere in the two cross-module fixture modules names the
     * given feature.
     *
     * <p>POPULATION: every class the fixture-api and fixture-impl-a compilation outputs
     * carry, enumerated from their code sources -- not a hand-listed set, so a default
     * added to either module later cannot slip past this check. The enumeration also
     * asserts that at least one {@code @DefaultVariant} WAS found in that population,
     * which is the discriminator between "looked and found none for this feature" and
     * "never read the fixture classes at all".
     *
     * @param featureType the feature the discriminator requires to have no default
     */
    private static void assertNoFixtureDefaultTargets(Class<?> featureType) {
        List<String> fixtureClassNames = new ArrayList<>();
        fixtureClassNames.addAll(classNamesIn(codeSourceOf(featureType)));
        fixtureClassNames.addAll(classNamesIn(codeSourceOf(crossModuleClass("FallbackCrossModuleCheckout"))));

        List<String> defaultsFound = new ArrayList<>();
        List<String> defaultsForFeature = new ArrayList<>();
        for (String className : fixtureClassNames) {
            Class<?> candidate;
            try {
                candidate = Class.forName(className, false, CrossModuleDefaultSteps.class.getClassLoader());
            } catch (Throwable notLoadable) {
                // A generated or synthetic class the fixture modules carry but this test
                // runtime cannot initialise carries no @DefaultVariant of its own.
                continue;
            }
            DefaultVariant declared = candidate.getAnnotation(DefaultVariant.class);
            if (declared == null) {
                continue;
            }
            defaultsFound.add(className);
            if (declared.of().equals(featureType)) {
                defaultsForFeature.add(className);
            }
        }

        assertThat(defaultsFound)
                .as("""
                        WHAT: not one @DefaultVariant class was found among the %d classes \
                        enumerated from the cross-module fixture modules.
                        WHY: this is a failure of the oracle's own fixture substrate, not an \
                        observation about the product. With an empty population the \
                        "%s has no default" precondition would hold vacuously, and the \
                        absence discriminator below would pass without ever reading the \
                        fixtures.
                        HOW: repair the enumeration or restore the @DefaultVariant fixture in \
                        flagzen-acceptance-tests/fixtures-impl-a; do not change production \
                        code in response to this message."""
                        .formatted(fixtureClassNames.size(), featureType.getSimpleName()))
                .isNotEmpty();
        assertThat(defaultsForFeature)
                .as("""
                        WHAT: the fixture modules declare a @DefaultVariant for %s: %s.
                        WHY: the step that follows reads a refusal as proof that no default \
                        answered this feature. With a default legitimately declared for it, a \
                        refusal would be the defect and an answer the correct outcome, so the \
                        discriminator would be inverted.
                        HOW: leave %s without a @DefaultVariant in both cross-module fixture \
                        modules; a feature that needs one belongs to a different scenario."""
                        .formatted(featureType.getName(), defaultsForFeature, featureType.getSimpleName()))
                .isEmpty();
    }

    /**
     * Enumerates the binary class names a compilation output carries.
     *
     * @param codeSourceLocation the code source location of a fixture class, as a URL string
     * @return every binary class name found under it
     */
    private static List<String> classNamesIn(String codeSourceLocation) {
        Path root;
        try {
            root = Path.of(java.net.URI.create(codeSourceLocation));
        } catch (RuntimeException e) {
            throw new AssertionError("""
                    WHAT: the fixture code source %s is not a readable local location.
                    WHY: this is a failure of the oracle's own fixture substrate, not an \
                    observation about the product -- the absence precondition cannot \
                    enumerate its population.
                    HOW: repair the acceptance support; do not change production code in \
                    response to this message."""
                    .formatted(codeSourceLocation), e);
        }
        if (Files.isDirectory(root)) {
            try (var paths = Files.walk(root)) {
                return paths.filter(path -> path.toString().endsWith(".class"))
                        .map(path -> root.relativize(path).toString())
                        .map(relative -> relative.substring(0, relative.length() - ".class".length()))
                        .map(relative -> relative.replace(java.io.File.separatorChar, '.').replace('/', '.'))
                        .toList();
            } catch (IOException e) {
                throw new AssertionError("""
                        WHAT: the fixture class output %s could not be enumerated.
                        WHY: this is a failure of the oracle's own fixture substrate, not an \
                        observation about the product.
                        HOW: repair the acceptance support; do not change production code in \
                        response to this message."""
                        .formatted(root), e);
            }
        }
        try (var jar = new java.util.jar.JarFile(root.toFile())) {
            return jar.stream()
                    .map(java.util.jar.JarEntry::getName)
                    .filter(name -> name.endsWith(".class"))
                    .map(name -> name.substring(0, name.length() - ".class".length()).replace('/', '.'))
                    .toList();
        } catch (IOException e) {
            throw new AssertionError("""
                    WHAT: the fixture archive %s could not be enumerated.
                    WHY: this is a failure of the oracle's own fixture substrate, not an \
                    observation about the product.
                    HOW: repair the acceptance support; do not change production code in \
                    response to this message."""
                    .formatted(root), e);
        }
    }

    private String refusalMessage() {
        assertThat(caughtException)
                .as("""
                        WHAT: no refusal was raised, so there is no message to inspect.
                        WHY: this step reads the refusal the preceding Then established; \
                        reaching it with none means startup admitted two competing defaults.
                        HOW: raise the disputed-default refusal from the catalog at \
                        startup.""")
                .isNotNull();
        return caughtException.getMessage();
    }

    private String outcomeDescription() {
        if (caughtException != null) {
            return "was refused with " + caughtException.getClass().getSimpleName()
                    + ": " + caughtException.getMessage();
        }
        return "returned '" + callResult + "'";
    }

    private String describeOutcome() {
        return dispatcher == null ? "no dispatcher" : dispatcher.getClass().getSimpleName();
    }

    private static Class<?> crossModuleClass(String simpleName) {
        try {
            return Class.forName("com.flagzen.acceptance.crossmodule.impl." + simpleName);
        } catch (ClassNotFoundException e) {
            throw new AssertionError("""
                    WHAT: the cross-module default variant class %s is absent from the test \
                    runtime classpath.
                    WHY: without the contributing module on the classpath this oracle cannot \
                    observe a cross-module default at all.
                    HOW: keep flagzen-acceptance-tests/fixtures-impl-a on the \
                    testImplementation classpath of flagzen-acceptance-tests."""
                    .formatted(simpleName), e);
        }
    }

    private static String codeSourceOf(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation().toString();
    }
}
