package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.acceptance.crossmodule.CrossModuleStartupHarness;
import com.flagzen.acceptance.crossmodule.ordered.api.OrderedCrossModuleCheckout;
import com.flagzen.spi.FlagProvider;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for the refusal of a cross-module variant that a condition- or
 * order-based feature can never evaluate.
 *
 * <p>Composed through the public consumer surface only. The refusing startup runs in a
 * child JVM through {@link CrossModuleStartupHarness}, which is itself an application:
 * {@link FlagZen#dispatcher} plus a {@link FlagProvider} written against the published
 * SPI. No {@code com.flagzen.internal} type is named anywhere on this path.
 *
 * <p>Why a child JVM rather than this one: the refusal is global to the JVM that builds
 * the feature catalog. A module that must be refused cannot sit on the shared test
 * runtime classpath without refusing startup for every other scenario in this suite, so
 * each scenario hands the child exactly the offending modules it wants judged. The
 * last scenario needs no offender and therefore runs in-process.
 *
 * <p>Both module artifacts are DECLARED by the build as system properties and never
 * discovered from the ambient environment, for the same reason
 * {@link IsolatedModuleCompiler} declares its own: a test worker's
 * {@code java.class.path} may be a manifest-only jar.
 */
public class CrossModuleOrderedRefusalSteps {

    /** Artifacts of the module contributing a plain variant to a condition-ordered feature. */
    private static final String ORDERED_CONTRIBUTOR_PROPERTY =
            "flagzen.acceptance.orderedContributorClasspath";

    /** Artifacts of the module contributing a variant that declares its own dispatch order. */
    private static final String CONDITIONED_CONTRIBUTOR_PROPERTY =
            "flagzen.acceptance.conditionedContributorClasspath";

    /** Base class path of the application the child JVM starts: the suite's own runtime. */
    private static final String BASE_CLASSPATH_PROPERTY = "flagzen.acceptance.compilerClasspath";

    /**
     * Class path entries of the contributing modules, in the order the scenario declared
     * them. Kept apart from the base so one startup can expose them reversed: classpath
     * order is exactly what the refusal may not depend on.
     */
    private final List<String> contributorClasspath = new ArrayList<>();

    /** Every message a startup in this scenario refused with, in the order they were raised. */
    private final List<String> refusals = new ArrayList<>();

    /** Flag values the in-process scenario's step-local provider answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();

    private String lastOutcomeTag;
    private String lastFailureType;
    private String lastCallResult;
    private String lastFlagKey;
    private String lastFlagValue;

    @Given("the feature {string} with flag key {string} chooses between its variants by order")
    public void theFeatureChoosesByOrder(String featureName, String flagKey) {
        // A declared input of every scenario below, checked rather than assumed: if the
        // fixture lost its order attribute the feature would become value-based and the
        // whole oracle would observe a different rule while still going green.
        assertThat(orderedFixtureDeclaresAnOrder())
                .as("""
                        WHAT: the feature %s (flag '%s') does not choose between its variants \
                        by order -- no variant in its own module declares a dispatch order.
                        WHY: this oracle is about a feature whose variants and predicates are \
                        fixed when its own module is compiled. A value-based feature merges \
                        contributions happily, so every refusal below would be testing a rule \
                        that does not apply.
                        HOW: keep the 'order' attribute on \
                        ClassicOrderedCrossModuleCheckout in \
                        flagzen-acceptance-tests/fixtures-ordered-api."""
                        .formatted(featureName, flagKey))
                .isTrue();
    }

    @Given("the feature {string} with flag key {string} chooses between its variants by value alone")
    public void theFeatureChoosesByValueAlone(String featureName, String flagKey) {
        assertThat(featureName)
                .as("""
                        WHAT: this step was written for the value-based cross-module feature \
                        and was given '%s' (flag '%s') instead.
                        WHY: the contributor-side half of the rule must be observed on a \
                        target that is NOT ordered, otherwise the target-side half could \
                        raise the refusal and the scenario would pass for the wrong reason.
                        HOW: name CrossModuleCheckout, whose own module declares no order."""
                        .formatted(featureName, flagKey))
                .isEqualTo("CrossModuleCheckout");
    }

    @And("the module {string} contributes the variant {string} for the value {string} of that feature")
    public void theModuleContributesTheVariantForTheValue(String module, String variantClass, String value) {
        addContributor(module, ORDERED_CONTRIBUTOR_PROPERTY, variantClass);
    }

    @And("the module {string} contributes the variant {string} for the value {string} declaring its own dispatch order")
    public void theModuleContributesTheVariantDeclaringItsOwnOrder(String module, String variantClass, String value) {
        addContributor(module, CONDITIONED_CONTRIBUTOR_PROPERTY, variantClass);
    }

    @And("no module contributes a variant that feature cannot evaluate")
    public void noModuleContributesAnUnevaluableVariant() {
        assertThat(contributorClasspath)
                .as("""
                        WHAT: an offending contributing module was declared for a scenario \
                        that promises there is none.
                        WHY: this scenario is the guard that the refusal does not over-fire \
                        on an ordered variant living in its OWN module; with an offender \
                        present it would observe the refusal instead.
                        HOW: do not combine this step with a contributing-module step.""")
                .isEmpty();
    }

    @When("the application starts with those modules and asks for the value {string} of flag {string}")
    public void theApplicationStartsWithThoseModules(String flagValue, String flagKey) {
        this.lastFlagKey = flagKey;
        this.lastFlagValue = flagValue;
        startApplication(contributorClasspath);
    }

    @When("the application starts again with those modules in the opposite order on its classpath")
    public void theApplicationStartsAgainInTheOppositeOrder() {
        List<String> reversed = new ArrayList<>(contributorClasspath);
        java.util.Collections.reverse(reversed);
        assertThat(reversed)
                .as("""
                        WHAT: reversing the contributing modules did not change their order, \
                        so this scenario cannot observe order-independence at all.
                        WHY: a refusal assembled in discovery order would read the same in \
                        both runs here and the byte-for-byte assertion would be free.
                        HOW: declare at least two contributing modules before this step.""")
                .isNotEqualTo(contributorClasspath);
        startApplication(reversed);
    }

    @When("the developer resolves {string} with the flag set to {string}")
    public void theDeveloperResolvesWithTheFlagSetTo(String featureName, String flagValue) {
        // In-process: this scenario installs no offending module, so the catalog this JVM
        // already built is the subject, and a consumer reaches it through FlagZen alone.
        flags.put("ordered-cross-module-checkout", flagValue);
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        try {
            FeatureDispatcher dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
            lastCallResult = dispatcher.resolve(OrderedCrossModuleCheckout.class).execute();
            lastOutcomeTag = CrossModuleStartupHarness.DISPATCHED;
        } catch (Exception failure) {
            lastOutcomeTag = CrossModuleStartupHarness.FAILED;
            lastFailureType = failure.getClass().getName();
            refusals.add(String.valueOf(failure.getMessage()));
        }
    }

    @Then("the application refuses to start and dispatches nothing")
    public void theApplicationRefusesToStart() {
        assertThat(lastOutcomeTag)
                .as("""
                        WHAT: the application did not refuse; it started and the call \
                        returned '%s'.
                        WHY: a contribution a condition- or order-based feature can never \
                        evaluate must stop startup. Accepting it leaves a variant the \
                        developer wrote permanently unreachable, with nothing said about it \
                        anywhere.
                        HOW: decide the refusal once while the feature catalog is built, \
                        before any proxy is created, and raise it as a FlagZenException."""
                        .formatted(lastCallResult))
                .isEqualTo(CrossModuleStartupHarness.FAILED);
        assertThat(lastFailureType)
                .as("""
                        WHAT: startup failed with %s rather than the library's own refusal \
                        type.
                        WHY: an operator must be able to tell a deliberate refusal from an \
                        incidental failure of the application they are starting.
                        HOW: raise com.flagzen.FlagZenException from the catalog build. It \
                        said: %s""".formatted(lastFailureType, lastRefusal()))
                .isEqualTo("com.flagzen.FlagZenException");
    }

    @And("the refusal names the unevaluable contributing class {string}")
    public void theRefusalNamesTheContributingClass(String contributingClass) {
        assertThat(lastRefusal())
                .as("""
                        WHAT: the refusal does not name the contributing class %s. It said: %s
                        WHY: the operator's only remedy is to act on a module, and the \
                        contributing class is the one fact that identifies which one. A \
                        refusal that withholds it is as unactionable as the silence it \
                        replaces.
                        HOW: carry the contributing class name from the contribution into \
                        the message."""
                        .formatted(contributingClass, lastRefusal()))
                .contains(contributingClass);
    }

    @And("the refusal names the feature {string}, its flag {string} and the value {string}")
    public void theRefusalNamesTheFeatureFlagAndValue(String featureName, String flagKey, String value) {
        assertThat(lastRefusal())
                .as("""
                        WHAT: the refusal does not name all of the feature %s, its flag '%s' \
                        and the variant value '%s'. It said: %s
                        WHY: one message may report several contributions at once, so each \
                        must be attributable to a feature, a flag and a value on its own.
                        HOW: report each offending (feature, flag, value, contributing class) \
                        together in its own entry."""
                        .formatted(featureName, flagKey, value, lastRefusal()))
                .contains(featureName)
                .contains(flagKey)
                .contains(value);
    }

    @And("the refusal states why with the words {string}")
    public void theRefusalStatesWhy(String phrase) {
        assertThat(lastRefusal())
                .as("""
                        WHAT: the refusal does not explain itself with the words "%s". It \
                        said: %s
                        WHY: the developer who wrote the variant believes it is correct, \
                        because nothing in their own module is wrong. Naming the limitation \
                        is what turns the refusal from an obstacle into an explanation.
                        HOW: state that a feature dispatching by condition or order fixes its \
                        variants when its own module is compiled, so a variant from another \
                        module can never be evaluated."""
                        .formatted(phrase, lastRefusal()))
                .contains(phrase);
    }

    @And("the refusal tells the operator how with the words {string}")
    public void theRefusalTellsTheOperatorHow(String phrase) {
        assertThat(lastRefusal())
                .as("""
                        WHAT: the refusal does not offer a remedy containing "%s". It said: %s
                        WHY: a refusal with no remedy leaves the operator to guess between \
                        moving the class, changing the feature and deleting the variant.
                        HOW: name both remedies -- move the class into the module that owns \
                        the feature, or remove the order and condition so the feature \
                        dispatches by value alone."""
                        .formatted(phrase, lastRefusal()))
                .contains(phrase);
    }

    @And("the refusal is not the unmatched-variant error that names no module")
    public void theRefusalIsNotTheUnmatchedVariantError() {
        assertThat(lastRefusal())
                .as("""
                        WHAT: the message still reads as the unmatched-variant error the \
                        operator met before this refusal existed: %s
                        WHY: this is the discriminator between a contribution genuinely \
                        refused and a contribution silently dropped and then blamed on the \
                        flag value at dispatch time. "Predicates evaluated: []" names \
                        neither the contributing module nor the limitation, and misdirects \
                        the reader towards their predicates.
                        HOW: refuse at catalog build, before any dispatch can be attempted."""
                        .formatted(lastRefusal()))
                .doesNotContain("Predicates evaluated")
                .doesNotContain("No variant matches flag value");
    }

    @And("the one refusal reports all {int} unevaluable contributions this scenario assembled")
    public void theOneRefusalReportsAllContributions(int expectedCount) {
        assertThat(refusals)
                .as("""
                        WHAT: this scenario assembled %d unevaluable contributions and \
                        startup produced %d separate refusals: %s
                        WHY: one refusal per offending module forces the operator to restart \
                        once per module. Everything decidable at catalog build must be \
                        reported together.
                        HOW: collect every offending pair while the catalog is built and \
                        raise one FlagZenException listing them all."""
                        .formatted(expectedCount, refusals.size(), refusals))
                .hasSize(1);
        assertThat(numberedEntries(lastRefusal()))
                .as("""
                        WHAT: the refusal does not list %d numbered entries. It said: %s
                        WHY: the count is meaningless without its population -- the operator \
                        must be able to see that every offending module on THIS classpath is \
                        accounted for, not just the first one found.
                        HOW: number the entries from 1 and emit one per offending (feature, \
                        contributing class) pair."""
                        .formatted(expectedCount, lastRefusal()))
                .hasSize(expectedCount);
    }

    @And("listed unevaluable contribution {int} names {string}")
    public void listedUnevaluableContributionNames(int position, String contributingClass) {
        List<String> entries = numberedEntries(lastRefusal());
        assertThat(entries.size())
                .as("""
                        WHAT: the refusal lists %d numbered entries, so there is no entry %d. \
                        It said: %s"""
                        .formatted(entries.size(), position, lastRefusal()))
                .isGreaterThanOrEqualTo(position);
        assertThat(entries.get(position - 1))
                .as("""
                        WHAT: numbered entry %d does not name %s. The entries were: %s
                        WHY: the reported order must be decided by the feature and class \
                        names, never by the order the classpath happened to be read in, or \
                        two identical deployments would produce two different messages and \
                        neither could be diffed against the other.
                        HOW: sort the offending pairs by feature type name, then by \
                        contributing class name, before numbering them."""
                        .formatted(position, contributingClass, entries))
                .contains(contributingClass);
    }

    @And("both startups refuse with the same message, byte for byte")
    public void bothStartupsRefuseWithTheSameMessage() {
        assertThat(refusals)
                .as("""
                        WHAT: this step compares two startups and %d refusal(s) were \
                        recorded: %s"""
                        .formatted(refusals.size(), refusals))
                .hasSize(2);
        assertThat(refusals.get(1))
                .as("""
                        WHAT: the two startups refused with different messages.
                        First:  %s
                        Second: %s
                        WHY: the two runs differ only in the order the contributing modules \
                        were put on the class path, and service provider order is \
                        classpath-dependent and unspecified. A message that moves with it \
                        cannot be compared between environments.
                        HOW: sort the offending pairs before rendering them, so discovery \
                        order cannot reach the message."""
                        .formatted(refusals.get(0), refusals.get(1)))
                .isEqualTo(refusals.get(0));
    }

    @Then("startup completes and the {string} variant handles the call")
    public void startupCompletesAndTheVariantHandlesTheCall(String variantName) {
        assertThat(lastOutcomeTag)
                .as("""
                        WHAT: resolving the condition-ordered feature did not dispatch; it \
                        failed with %s: %s
                        WHY: an ordered variant declared in the feature's OWN module is \
                        already baked into that feature's proxy, and it also announces \
                        itself as a contribution. The refusal must ignore that announcement \
                        in silence; refusing it would stop startup for every ordered feature \
                        that exists today.
                        HOW: refuse a contribution only when the contributing module could \
                        NOT see the feature when it was compiled."""
                        .formatted(lastFailureType, refusals.isEmpty() ? "" : lastRefusal()))
                .isEqualTo(CrossModuleStartupHarness.DISPATCHED);
        assertThat(lastCallResult)
                .as("""
                        WHAT: the call was handled by '%s' rather than by %s.
                        WHY: the baked ordered dispatch must be byte-identical to what it was \
                        before contributions existed.
                        HOW: leave the ordered proxy's construction untouched."""
                        .formatted(lastCallResult, variantName))
                .isEqualTo(variantName);
    }

    /**
     * Starts the application in a child JVM over the suite's own runtime plus exactly the
     * given contributing modules, and records what it printed.
     */
    private void startApplication(List<String> extraClasspath) {
        List<String> classpath = new ArrayList<>();
        classpath.add(declaredProperty(BASE_CLASSPATH_PROPERTY));
        classpath.addAll(extraClasspath);

        List<String> command = new ArrayList<>(List.of(
                javaExecutable(),
                "-classpath", String.join(java.io.File.pathSeparator, classpath),
                CrossModuleStartupHarness.class.getName(),
                lastFlagKey,
                lastFlagValue));

        String output = run(command);
        // The application also logs to the error stream -- a startup warning about some
        // other feature's declared values, for instance -- and those lines are interleaved
        // ahead of the harness's own. The outcome tag is located rather than assumed to be
        // first, so an unrelated log line can never be read as the application's answer.
        List<String> lines = new ArrayList<>(Arrays.asList(output.split("\\R", -1)));
        int tag = indexOfOutcomeTag(lines);
        if (tag < 0) {
            throw new AssertionError(brokenSubstrate(
                    "the application harness printed no outcome tag. It printed:\n" + output));
        }
        List<String> reported = lines.subList(tag, lines.size());
        lastOutcomeTag = reported.get(0).trim();
        if (CrossModuleStartupHarness.FAILED.equals(lastOutcomeTag)) {
            lastFailureType = reported.size() > 1 ? reported.get(1).trim() : "";
            refusals.add(String.join("\n", reported.subList(Math.min(2, reported.size()), reported.size())).trim());
            lastCallResult = null;
        } else {
            lastFailureType = null;
            lastCallResult = reported.size() > 1 ? reported.get(1).trim() : "";
        }
    }

    /** Index of the harness's own outcome line, or -1 when it printed none. */
    private static int indexOfOutcomeTag(List<String> lines) {
        for (int index = 0; index < lines.size(); index++) {
            String line = lines.get(index).trim();
            if (CrossModuleStartupHarness.FAILED.equals(line)
                    || CrossModuleStartupHarness.DISPATCHED.equals(line)) {
                return index;
            }
        }
        return -1;
    }

    /** Adds one contributing module's artifacts, declared by the build, to this scenario. */
    private void addContributor(String module, String property, String variantClass) {
        String artifacts = declaredProperty(property);
        assertThat(artifacts)
                .as(brokenSubstrate(("module '%s', which contributes %s, resolved to no artifact "
                        + "through the declared input '%s'").formatted(module, variantClass, property)))
                .isNotBlank();
        Stream.of(artifacts.split(java.io.File.pathSeparator))
                .filter(entry -> !entry.isBlank())
                .forEach(contributorClasspath::add);
    }

    /**
     * Returns true when the condition-ordered fixture feature really is ordered.
     *
     * <p>Read from the feature's own published shape, because {@code @Variant} has CLASS
     * retention and cannot be read back at runtime: an ordered feature's generated proxy
     * declares no variant-map constructor parameter, which is the very limitation this
     * oracle is about, so this is the directly relevant observation rather than a proxy
     * for one.
     */
    private static boolean orderedFixtureDeclaresAnOrder() {
        try {
            Class<?> proxy = Class.forName(
                    "com.flagzen.acceptance.crossmodule.ordered.api.OrderedCrossModuleCheckout_FlagZenProxy");
            return Stream.of(proxy.getDeclaredConstructors())
                    .allMatch(ctor -> Stream.of(ctor.getParameterTypes()).noneMatch(Map.class::equals));
        } catch (ClassNotFoundException e) {
            throw new AssertionError(brokenSubstrate(
                    "the condition-ordered fixture feature generated no proxy at all"), e);
        }
    }

    /** The numbered entries of a multi-problem refusal, in the order it listed them. */
    private static List<String> numberedEntries(String message) {
        return Stream.of(message.split("\\R"))
                .map(String::strip)
                .filter(line -> line.matches("^\\d+[.)].*"))
                .toList();
    }

    private String lastRefusal() {
        assertThat(refusals)
                .as(brokenSubstrate("no refusal message was recorded by this scenario"))
                .isNotEmpty();
        return refusals.get(refusals.size() - 1);
    }

    private static String run(List<String> command) {
        try {
            Process process = new ProcessBuilder(command).redirectErrorStream(true).start();
            String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            if (!process.waitFor(2, TimeUnit.MINUTES)) {
                process.destroyForcibly();
                throw new AssertionError(brokenSubstrate("the application harness did not finish"));
            }
            return output;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new AssertionError(brokenSubstrate("interrupted while starting the application"), e);
        }
    }

    private static String javaExecutable() {
        return Path.of(System.getProperty("java.home"), "bin", "java").toString();
    }

    private static String declaredProperty(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new AssertionError(brokenSubstrate(
                    "the declared input '%s' was not set by the build".formatted(name)));
        }
        return value;
    }

    /**
     * Marks a failure of the oracle's own substrate, so it can never be misread as the
     * product failing the promise under test.
     */
    private static String brokenSubstrate(String what) {
        return """
                WHAT: BROKEN TEST SUBSTRATE -- %s.
                WHY: this is a defect of the acceptance harness, not an observation about \
                the library. Reading it as a product failure would send the crafter after \
                the wrong defect.
                HOW: repair the acceptance support in flagzen-acceptance-tests/build.gradle.kts \
                and the cross-module fixture subprojects.""".formatted(what);
    }
}
