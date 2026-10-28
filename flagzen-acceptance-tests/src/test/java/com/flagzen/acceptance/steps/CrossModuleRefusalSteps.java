package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.FlagZenException;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.spi.FlagProvider;
import io.cucumber.java.After;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for the admission of contributed variants: a module that claims a
 * variant value another module already claims, and a module that contributes a value
 * the feature never declared.
 *
 * <p>Composed through the public consumer surface only --
 * {@link FlagZen#dispatcher(java.util.function.Consumer)} plus a step-local
 * {@link FlagProvider} written against the published SPI. No {@code com.flagzen.internal}
 * type is named here: an operator meets this refusal through the published entry point
 * or not at all.
 *
 * <p>Each scenario compiles the fixture modules it wants to be judged on into their own
 * class output directories and exposes exactly those for the duration of the scenario
 * (see {@link IsolatedModuleCompiler}). The refusal is global, so a permanently
 * installed bad module would refuse startup for every other scenario in this suite.
 */
public class CrossModuleRefusalSteps {

    private static final String API_PACKAGE = "com.flagzen.acceptance.crossmodule.admission.api";
    private static final String IMPL_PACKAGE_ROOT = "com.flagzen.acceptance.crossmodule.admission";

    /**
     * Created on first use, never in a field initialiser: Cucumber instantiates every
     * glue class that declares a hook for EVERY scenario in the suite, and this oracle's
     * declared-input checks and work directory must only be exercised by its own
     * scenarios.
     */
    private IsolatedModuleCompiler compiler;

    /** Class output of the api edition the application itself runs against. */
    private final List<Path> apiClasspath = new ArrayList<>();

    /**
     * Class output directories of the contributing modules, in declaration order. Kept
     * apart from the api so one startup can expose them in the opposite order: provider
     * order is what the design forbids the refusal from depending on.
     */
    private final List<Path> contributorClasspath = new ArrayList<>();

    /** Every refusal message raised by this scenario, in the order startup raised them. */
    private final List<String> refusals = new ArrayList<>();

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();

    private String featureName;
    private String flagKey;
    private List<String> declaredValues = List.of();

    /** Class output of the api edition the contributing modules compile against. */
    private Path currentApiClasses;

    /**
     * Class output of an earlier api edition, deliberately NOT exposed at runtime: that
     * skew is what makes a contributed-but-undeclared value reachable at all.
     */
    private Path earlierApiClasses;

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

    @Given("the feature {string} is published with flag key {string} declaring the variant values {string}")
    public void theFeatureIsPublishedDeclaringTheVariantValues(String feature, String key, String values) {
        this.featureName = feature;
        this.flagKey = key;
        this.declaredValues = splitValues(values);
        this.currentApiClasses = compiler().compile("api-current",
                Map.of(apiSourcePath(feature), featureSource(feature, key, declaredValues)),
                List.of());
        apiClasspath.add(currentApiClasses);
    }

    @And("an earlier edition of {string} also declared the variant value {string}")
    public void anEarlierEditionAlsoDeclaredTheVariantValue(String feature, String retiredValue) {
        List<String> earlierValues = new ArrayList<>(declaredValues);
        earlierValues.add(retiredValue);
        // Compiled, then left OFF the runtime class path: the application runs against the
        // current edition while the contributing module was built against this one. No
        // compile-time check in any module can see that composition, which is why this
        // observation stays valid even after a later compile-time diagnostic ships.
        this.earlierApiClasses = compiler().compile("api-earlier",
                Map.of(apiSourcePath(feature), featureSource(feature, flagKey, earlierValues)),
                List.of());
    }

    @And("the module {string} contributes the variant {string} for the declared value {string}")
    public void theModuleContributesTheVariantForTheDeclaredValue(String module, String variantClass, String value) {
        assertThat(declaredValues)
                .as("""
                        WHAT: '%s' is not among the values feature %s declares (%s), so this \
                        Given does not set up the stimulus it claims to.
                        WHY: the duplicate-claim observation must use a value the feature \
                        DECLARES, otherwise the undeclared-value rule could raise the refusal \
                        instead and the scenario would pass for the wrong reason.
                        HOW: use a value listed in the feature's declared values, or use the \
                        earlier-edition step for an undeclared one."""
                        .formatted(value, featureName, declaredValues))
                .contains(value);
        compileContributingModule(module, variantClass, value, currentApiClasses);
    }

    @And("the module {string} contributes the variant {string} for the value {string} of the edition it was compiled against")
    public void theModuleContributesTheVariantForTheValueOfItsOwnEdition(String module, String variantClass, String value) {
        assertThat(declaredValues)
                .as("""
                        WHAT: '%s' is among the values feature %s currently declares (%s), so \
                        this Given does not produce an undeclared contribution.
                        WHY: the undeclared-value observation needs a value the running \
                        feature does NOT declare; a declared one would make the scenario \
                        green without the admission rule existing.
                        HOW: retire the value from the current edition and declare it only in \
                        the earlier edition."""
                        .formatted(value, featureName, declaredValues))
                .doesNotContain(value);
        assertThat(earlierApiClasses)
                .as("""
                        WHAT: no earlier api edition was compiled, so there is nothing \
                        declaring '%s' for this module to compile against.
                        WHY: without the edition skew the contributing module would not \
                        compile, and a compilation failure is a BROKEN substrate, never a \
                        product observation.
                        HOW: precede this step with the earlier-edition Given."""
                        .formatted(value))
                .isNotNull();
        compileContributingModule(module, variantClass, value, earlierApiClasses);
    }

    @When("the application starts with those modules on its classpath")
    public void theApplicationStartsWithThoseModulesOnItsClasspath() {
        startApplicationWith(contributorClasspath);
    }

    @When("the application starts again with the contributing modules in the opposite classpath order")
    public void theApplicationStartsAgainInTheOppositeClasspathOrder() {
        assertThat(contributorClasspath)
                .as("""
                        WHAT: this scenario exposed %d contributing module(s), so there is no \
                        second order to read the classpath in.
                        WHY: the permuted run is what makes the determinism claim \
                        falsifiable; with fewer than two contributors it would observe \
                        nothing.
                        HOW: contribute at least two modules before this step."""
                        .formatted(contributorClasspath.size()))
                .hasSizeGreaterThan(1);
        List<Path> reversed = new ArrayList<>(contributorClasspath);
        java.util.Collections.reverse(reversed);
        startApplicationWith(reversed);
    }

    /**
     * Starts the application through its public entry point over the api edition plus the
     * contributing modules in the given order. The Then steps, not this helper,
     * discriminate a refusal from a successful start.
     *
     * @param contributorOrder contributing module class output directories, in the order
     *                         startup discovery should read them
     */
    private void startApplicationWith(List<Path> contributorOrder) {
        flags.put(flagKey, "STREAMLINED");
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

    @Then("startup is refused before any feature proxy exists")
    public void startupIsRefusedBeforeAnyFeatureProxyExists() {
        assertThat(caughtException)
                .as("""
                        WHAT: startup completed and handed back %s instead of refusing the \
                        classpath this scenario assembled.
                        WHY: the admission problems this scenario built are decidable the \
                        moment the catalog is assembled, from the contributions and the \
                        feature's declared values alone. Admitting them means the operator \
                        learns nothing at startup and meets the consequence later, as a \
                        dispatch that reaches an arbitrary one of two implementations or \
                        none at all.
                        HOW: fold every contribution into the catalog at build time, collect \
                        the admission problems, and raise FlagZenException from the catalog \
                        before any proxy is created."""
                        .formatted(describeOutcome()))
                .isNotNull()
                .isInstanceOf(FlagZenException.class);
        assertThat(caughtException)
                .as("""
                        WHAT: the failure is an UnmatchedVariantException -- the per-dispatch \
                        symptom -- not a startup refusal: %s
                        WHY: this is the discriminator between the promised behaviour and \
                        today's. A conflict that surfaces only when some flag value happens \
                        to be dispatched names the flag value, not the modules that \
                        disagree, and arrives after the application is already serving.
                        HOW: decide admission while the catalog is built, not on the \
                        dispatch path."""
                        .formatted(caughtException.getMessage()))
                .isNotInstanceOf(UnmatchedVariantException.class);
        assertThat(dispatcher)
                .as("""
                        WHAT: a dispatcher was handed to the application even though startup \
                        was refused.
                        WHY: a refusal that still yields a usable dispatcher is not a \
                        refusal; the application would run on a catalog already known to be \
                        ambiguous.
                        HOW: let the FlagZenException propagate out of the dispatcher \
                        construction so no object is produced.""")
                .isNull();
    }

    @Then("the refusal names the variant value {string} of flag {string}")
    public void theRefusalNamesTheVariantValueOfFlag(String value, String key) {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not name both the variant value '%s' and the \
                        flag key '%s'. It said:
                        %s
                        WHY: the operator has to find the defect in a classpath of many \
                        modules; a refusal that withholds which value of which flag is \
                        disputed cannot be acted on.
                        HOW: name the flag key and the disputed variant value in the \
                        refusal."""
                        .formatted(value, key, refusalMessage()))
                .contains(value)
                .contains(key);
    }

    @And("the refusal names the contributing classes {string} and {string}")
    public void theRefusalNamesTheContributingClasses(String first, String second) {
        List<String> sorted = new ArrayList<>(List.of(first, second));
        sorted.sort(null);
        String message = refusalMessage();
        assertThat(message)
                .as("""
                        WHAT: the refusal does not name both classes that claim the value \
                        (%s and %s). It said:
                        %s
                        WHY: naming only one leaves the operator to guess which of the two \
                        modules to change; naming both is the whole remedy.
                        HOW: carry the full set of claiming class names into the refusal, \
                        sorted, so the message is byte-identical whatever order the \
                        classpath is read in."""
                        .formatted(first, second, message))
                .contains(first)
                .contains(second);
        assertThat(message.indexOf(sorted.get(0)))
                .as("""
                        WHAT: the two claiming classes are not named in sorted order (%s \
                        before %s). It said:
                        %s
                        WHY: discovery order is classpath-dependent and unspecified, so an \
                        order that follows it makes the refusal differ between environments \
                        and between runs on one machine.
                        HOW: sort the claiming class names before rendering them."""
                        .formatted(sorted.get(0), sorted.get(1), message))
                .isLessThan(message.indexOf(sorted.get(1)));
    }

    @And("both refusals are the same message, byte for byte")
    public void bothRefusalsAreTheSameMessageByteForByte() {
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
                        HOW: fold contributions into a set keyed by (feature, variant value) \
                        and render the claiming class names sorted, so the refusal is a \
                        function of the classpath's CONTENT and never of its order."""
                        .formatted(refusals.get(0), refusals.get(1)))
                .isEqualTo(refusals.get(0));
    }

    @And("the refusal names the contributing class {string}")
    public void theRefusalNamesTheContributingClass(String variantClass) {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not name the contributing class %s. It said:
                        %s
                        WHY: the value alone does not locate the defect -- the operator needs \
                        the class, and therefore the module, that contributed it.
                        HOW: name the contributing class in the refusal."""
                        .formatted(variantClass, refusalMessage()))
                .contains(variantClass);
    }

    @And("the refusal reports {string} as the values the feature declares, in that order")
    public void theRefusalReportsTheValuesTheFeatureDeclares(String values) {
        List<String> expected = splitValues(values);
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not report the feature's declared values %s. \
                        It said:
                        %s
                        WHY: this is the population the rejected value was judged against. \
                        Without it the operator cannot tell a typo in the contribution from a \
                        value that was retired from the feature, and the two have opposite \
                        fixes.
                        HOW: report the feature's declared values alongside the rejected \
                        one, in the order the feature declares them."""
                        .formatted(expected, refusalMessage()))
                .contains(expected);
        // The WHOLE declared sequence, pairwise: first-before-last alone would admit
        // alphabetical rendering (CLASSIC, PREMIUM, STREAMLINED), which is exactly the
        // order the enum does NOT declare.
        String message = refusalMessage();
        List<Integer> positions = expected.stream().map(message::indexOf).toList();
        for (int index = 1; index < expected.size(); index++) {
            assertThat(positions.get(index))
                    .as("""
                            WHAT: the refusal reports the declared values out of declaration \
                            order: '%s' is expected to follow '%s', but does not. Expected \
                            sequence %s. It said:
                            %s
                            WHY: declaration order is the order the operator reads in the \
                            feature's own Variant enum, and it is the only order that is a \
                            function of the source rather than of a collection's iteration. \
                            Alphabetical or hash order makes the refusal disagree with the \
                            source the operator is about to edit, and with the wording the \
                            compiler already uses for the same mistake.
                            HOW: carry the declared values as an ordered list taken from the \
                            enum's declaration order and render them in that order."""
                            .formatted(expected.get(index), expected.get(index - 1), expected, message))
                    .isGreaterThan(positions.get(index - 1));
        }
    }

    @And("the refusal tells the operator to remove one contribution or give it a distinct value")
    public void theRefusalTellsTheOperatorToRemoveOneContributionOrRename() {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not tell the operator what to do about the \
                        competing claims. It said:
                        %s
                        WHY: a refusal that states only what went wrong leaves the operator \
                        to infer the remedy; for competing claims the remedy is a choice \
                        between two actions and the message must say so.
                        HOW: state both remedies -- remove one of the contributions, or give \
                        one of them a distinct variant value. Each remedy must be a phrase \
                        the operator can act on, not a bare verb: assert on \
                        'remove one of the contributions' and 'a distinct variant value'."""
                        .formatted(refusalMessage()))
                // Discriminating multi-word phrases: a single word such as "remove" or
                // "distinct" matches incidental prose and would pass on a message that
                // states no remedy at all.
                .containsIgnoringCase("remove one of the contributions")
                .containsIgnoringCase("a distinct variant value");
    }

    @And("the refusal tells the operator to declare the value or correct the contribution")
    public void theRefusalTellsTheOperatorToDeclareOrCorrect() {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not tell the operator what to do about the \
                        undeclared value. It said:
                        %s
                        WHY: the defect has two legitimate fixes -- the feature should have \
                        declared the value, or the contribution named the wrong one -- and \
                        only the operator knows which was intended.
                        HOW: state both remedies -- add the value to the feature's Variant \
                        enum, or correct the contribution. Each remedy must be a phrase the \
                        operator can act on, not a bare verb: assert on \
                        'add the value to the Variant enum' and \
                        'correct the contribution'."""
                        .formatted(refusalMessage()))
                // Discriminating multi-word phrases: "add" and "correct" occur in ordinary
                // prose and in words such as "address", so neither discriminates a stated
                // remedy from its absence.
                .containsIgnoringCase("add the value to the Variant enum")
                .containsIgnoringCase("correct the contribution");
    }

    @And("the one refusal reports all {int} admission problems this scenario assembled")
    public void theOneRefusalReportsAllAdmissionProblems(int problemCount) {
        // COUNT with its POPULATION, stated precisely: the problems this scenario
        // ASSEMBLED -- one disputed value (STREAMLINED, claimed by two classes) and one
        // undeclared value (LEGACY) -- not every problem the running classpath carries.
        // The isolated loader is ADDITIVE over the suite's own fixtures, so "the
        // classpath" is a wider population than this scenario constructed or owns.
        // "Exactly one refusal" observed DIRECTLY on the population this scenario's
        // startups raised, not only as the absence of suppressed causes: a second
        // FlagZenException thrown from a second startup would leave the suppressed array
        // of the first empty and go unseen.
        assertThat(refusals)
                .as("""
                        WHAT: this scenario's startup raised %d refusal(s), not the single \
                        one the promise names. It raised:
                        %s
                        WHY: the promise is ONE refusal per startup carrying every assembled \
                        problem. More than one means the catalog stops at the first problem \
                        class it meets, so the operator pays one startup cycle per defect; \
                        none means the classpath was admitted.
                        HOW: collect every admission problem in a single fold over the merged \
                        catalog and raise exactly one FlagZenException from it."""
                        .formatted(refusals.size(), refusals))
                .hasSize(1);
        assertThat(caughtException.getSuppressed())
                .as("""
                        WHAT: startup raised more than one refusal (%d suppressed alongside \
                        the first).
                        WHY: the promise is ONE refusal listing every problem, so the \
                        operator fixes an assembled classpath in one pass instead of \
                        restarting once per defect.
                        HOW: collect the admission problems in a single fold and raise one \
                        FlagZenException listing them."""
                        .formatted(caughtException.getSuppressed().length))
                .isEmpty();
        assertThat(numberedProblemCount())
                .as("""
                        WHAT: the single refusal lists %d numbered problems, not the %d this \
                        scenario assembled. It said:
                        %s
                        WHY: reporting the first problem and stopping hands the operator one \
                        startup cycle per defect and hides how many remain; reporting more \
                        than were constructed means a problem was counted twice.
                        HOW: number each independent admission problem in the one refusal, \
                        ordered by feature type, then variant value, then kind."""
                        .formatted(numberedProblemCount(), problemCount, refusalMessage()))
                .isEqualTo(problemCount);
    }

    @And("listed problem {int} concerns variant value {string} and names {string}")
    public void listedProblemConcernsVariantValueAndNames(int position, String variantValue, String classNames) {
        List<String> entries = problemEntries();
        assertThat(entries)
                .as("""
                        WHAT: the refusal lists %d numbered problem entries, so there is no \
                        entry at position %d. It said:
                        %s
                        WHY: the reported order is itself part of the promise -- without a \
                        numbered entry at this position there is nothing whose order can be \
                        read.
                        HOW: render each admission problem as its own numbered entry, one per \
                        line, ordered by feature type name, then variant value, then problem \
                        kind."""
                        .formatted(entries.size(), position, refusalMessage()))
                .hasSizeGreaterThanOrEqualTo(position);
        String entry = entries.get(position - 1);
        assertThat(entry)
                .as("""
                        WHAT: numbered problem %d is not the problem for variant value '%s'. \
                        That position reads:
                        %s
                        The whole refusal said:
                        %s
                        WHY: with both problems belonging to one feature type, the order is \
                        decided by variant value, so '%s' must occupy this position. An order \
                        that instead follows the fold's iteration or the classpath makes the \
                        same two defects produce different refusals in different \
                        environments, and the message stops being a fixed, searchable \
                        diagnostic.
                        HOW: sort the collected problems by feature type name, then variant \
                        value, then problem kind before numbering them."""
                        .formatted(position, variantValue, entry, refusalMessage(), variantValue))
                .contains(variantValue);
        for (String className : splitValues(classNames)) {
            assertThat(entry)
                    .as("""
                            WHAT: numbered problem %d, the problem for variant value '%s', \
                            does not name the contributing class %s. That position reads:
                            %s
                            WHY: the class names are what locate this problem's defect; if \
                            they sit in a different entry than the value they dispute, the \
                            operator reads one problem's remedy against another problem's \
                            classes. Naming them here is also the discriminator that the \
                            entry at this position really is this problem, rather than one \
                            that merely mentions the value while reporting the feature's \
                            declared values.
                            HOW: render each problem as a self-contained entry carrying its \
                            own variant value, its own contributing class names sorted, and \
                            its own remedy."""
                            .formatted(position, variantValue, className, entry))
                    .contains(className);
        }
    }

    @Then("startup completes and hands the application a dispatcher")
    public void startupCompletesAndHandsTheApplicationADispatcher() {
        assertThat(caughtException)
                .as("""
                        WHAT: startup was refused for a classpath that carries no admission \
                        problem: %s
                        WHY: admission must refuse exactly the ambiguous and undeclared \
                        claims. A rule that also refuses a well-assembled classpath would \
                        break every module that contributes a variant correctly.
                        HOW: raise the refusal only for a value claimed by two differently \
                        named classes, or for a contributed value the feature's declared \
                        values exclude."""
                        .formatted(caughtException == null ? "" : caughtException.getMessage()))
                .isNull();
        assertThat(dispatcher)
                .as("""
                        WHAT: startup returned no dispatcher for a well-assembled classpath.
                        WHY: the application cannot resolve a single feature without it.
                        HOW: return the constructed dispatcher when admission finds no \
                        problem.""")
                .isNotNull();
    }

    @And("the admitted variant {string} handles the call for flag value {string}")
    public void theAdmittedVariantHandlesTheCall(String variantClass, String flagValue) {
        flags.put(flagKey, flagValue);
        Class<?> featureType = compiler().loadIsolated(API_PACKAGE + "." + featureName);
        try {
            Object proxy = dispatcher.resolve(featureType);
            callResult = String.valueOf(featureType.getMethod("execute").invoke(proxy));
        } catch (ReflectiveOperationException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            callResult = cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
        // The discriminator that makes the three refusal scenarios' silence meaningful:
        // this one proves the admission pass actually READS the isolated classpath. Without
        // it, an implementation that never looked at the contributions at all would satisfy
        // "no refusal here" exactly as well as a correct one.
        assertThat(callResult)
                .as("""
                        WHAT: the admitted contribution %s did not handle the call for flag \
                        value '%s'; the dispatch produced '%s'.
                        WHY: this observation is what distinguishes "admission looked at this \
                        classpath and found it sound" from "admission never read it at all". \
                        Both leave the other scenarios silent, and only one of them is \
                        correct.
                        HOW: admit a sound contribution into the feature's merged variant map \
                        unchanged; the admission rule adds refusals and removes no variant."""
                        .formatted(variantClass, flagValue, callResult))
                .isEqualTo(variantClass);
    }

    private void compileContributingModule(String module, String variantClass, String value, Path apiClasses) {
        String packageName = IMPL_PACKAGE_ROOT + "." + module;
        Path classes = compiler().compile("impl-" + module,
                Map.of(packageName.replace('.', '/') + "/" + variantClass + ".java",
                        variantSource(packageName, variantClass, value)),
                List.of(apiClasses));
        contributorClasspath.add(classes);
    }

    private static String apiSourcePath(String feature) {
        return API_PACKAGE.replace('.', '/') + "/" + feature + ".java";
    }

    /** Fixture fact: a feature interface published by a module that owns no variant. */
    private String featureSource(String feature, String key, List<String> values) {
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
                """.formatted(API_PACKAGE, key, feature, String.join(",\n        ", values));
    }

    /** Fixture fact: a variant compiled in a module the feature's module cannot see. */
    private String variantSource(String packageName, String variantClass, String value) {
        return """
                package %s;

                import com.flagzen.Variant;
                import %s.%s;

                @Variant(value = "%s", of = %s.class)
                public class %s implements %s {

                    @Override
                    public String execute() {
                        return "%s";
                    }
                }
                """.formatted(packageName, API_PACKAGE, featureName, value, featureName,
                        variantClass, featureName, variantClass);
    }

    private String refusalMessage() {
        assertThat(caughtException)
                .as("""
                        WHAT: no refusal was raised, so there is no message to inspect.
                        WHY: this step reads the refusal the preceding Then established; \
                        reaching it with none means startup admitted the classpath.
                        HOW: raise the admission refusal from the catalog at startup.""")
                .isNotNull();
        return caughtException.getMessage();
    }

    /**
     * Counts the consecutively numbered problem entries in the one refusal.
     *
     * <p>A marker counts only where it STARTS a line (leading whitespace allowed), as
     * either "1)" or "1." -- the two renderings of an enumeration -- so the oracle
     * observes enumeration without dictating punctuation. A digit followed by a dot or a
     * paren anywhere in the prose does not count: version numbers such as "2.0.0", a
     * decimal flag value, or a parenthesised reference would otherwise inflate the count
     * and let a refusal that enumerates nothing pass.
     */
    private int numberedProblemCount() {
        return problemEntries().size();
    }

    /**
     * Splits the one refusal into its consecutively numbered problem entries. Entry n
     * runs from its own marker line up to the next marker line, so each entry carries the
     * value, classes and remedy rendered beneath its number.
     */
    private List<String> problemEntries() {
        String[] lines = refusalMessage().split("\n", -1);
        List<String> entries = new ArrayList<>();
        StringBuilder current = null;
        int expected = 1;
        for (String line : lines) {
            if (startsWithMarker(line, expected)) {
                if (current != null) {
                    entries.add(current.toString());
                }
                current = new StringBuilder(line);
                expected++;
            } else if (current != null) {
                current.append('\n').append(line);
            }
        }
        if (current != null) {
            entries.add(current.toString());
        }
        return entries;
    }

    private static boolean startsWithMarker(String line, int number) {
        String stripped = line.stripLeading();
        return stripped.startsWith(number + ")") || stripped.startsWith(number + ".");
    }

    private static List<String> splitValues(String values) {
        return Arrays.stream(values.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }

    private String describeOutcome() {
        return dispatcher == null ? "no dispatcher" : dispatcher.getClass().getSimpleName();
    }
}
