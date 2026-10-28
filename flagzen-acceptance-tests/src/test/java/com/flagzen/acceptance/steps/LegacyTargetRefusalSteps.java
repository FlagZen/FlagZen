package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.FlagZenException;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import io.cucumber.java.After;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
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
 * Step definitions for the admission of a contributed variant whose TARGET feature was
 * compiled by an older FlagZen -- metadata that reports a version below 3 and therefore
 * cannot report its declared variant values, its value type, or whether it dispatches by
 * condition order.
 *
 * <p>Composed through the public consumer surface only --
 * {@link FlagZen#dispatcher(java.util.function.Consumer)} plus a step-local
 * {@link FlagProvider} written against the published SPI. No {@code com.flagzen.internal}
 * type is named here: an operator meets this refusal through the published entry point or
 * not at all.
 *
 * <p>The stimulus is a pair of fixture modules compiled for the scenario, exposed only
 * for its duration (see {@link IsolatedModuleCompiler}). The refusal is global to the
 * catalog, so a permanently installed stale target carrying a contribution would refuse
 * startup for every other runtime-dispatch scenario in this suite.
 *
 * <p>The published module is compiled with annotation processing OFF, which is the only
 * way to produce the shape under test: a {@code @Feature} interface with a hand-written
 * metadata and no generated metadata beside it. With the processor on, a second metadata
 * would claim the same feature type and the scenario would observe the duplicate-metadata
 * refusal instead.
 *
 * <p>Every fixture source is a DECLARED FILE under
 * {@code src/test/resources/crossmodule/legacy-target/}, never a string built here, so a
 * reader can read the exact stimulus the scenario compiles.
 */
public class LegacyTargetRefusalSteps {

    /** Root of the declared fixture sources, on the test classpath as resources. */
    private static final String FIXTURES = "crossmodule/legacy-target/";

    private static final String API_PACKAGE_PATH = "com/flagzen/acceptance/crossmodule/legacy/";

    private static final String IMPL_PACKAGE_PATH = "com/flagzen/acceptance/crossmodule/legacyimpl/";

    private static final String METADATA_SERVICE = "META-INF/services/com.flagzen.spi.FeatureMetadata";

    private static final String CONTRIBUTION_SERVICE = "META-INF/services/com.flagzen.spi.VariantContribution";

    /** The version the cross-module checks need; the fixture target reports less. */
    private static final int CHECKED_METADATA_VERSION = 3;

    /**
     * Created on first use, never in a field initialiser: Cucumber instantiates every glue
     * class that declares a hook for EVERY scenario in the suite, and this oracle's
     * declared-input checks and work directory must only be exercised by its own
     * scenarios.
     */
    private IsolatedModuleCompiler compiler;

    /** Class output of the published module, compiled as an older FlagZen would have. */
    private Path apiClasses;

    /** Class output directories of the contributing modules, in declaration order. */
    private final List<Path> contributorClasspath = new ArrayList<>();

    /**
     * Simple names of the contributing variant classes, in the SAME order as
     * {@link #contributorClasspath} -- that is, in the order the class path carries them,
     * which the order-independence observation needs to be able to contrast with sorted
     * order.
     */
    private final List<String> contributedClassNames = new ArrayList<>();

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();

    private String featureName;
    private String flagKey;
    private int reportedVersion;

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

    @Given("a feature {string} with flag key {string} is published by a module compiled by an older FlagZen")
    public void aFeatureIsPublishedByAModuleCompiledByAnOlderFlagZen(String feature, String key) {
        this.featureName = feature;
        this.flagKey = key;
        this.apiClasses = compiler().compile("legacy-api",
                Map.of(
                        API_PACKAGE_PATH + "LegacyCheckout.java", fixture("api/" + API_PACKAGE_PATH + "LegacyCheckout.java"),
                        API_PACKAGE_PATH + "ClassicLegacyCheckout.java", fixture("api/" + API_PACKAGE_PATH + "ClassicLegacyCheckout.java"),
                        API_PACKAGE_PATH + "LegacyCheckoutMetadata.java", fixture("api/" + API_PACKAGE_PATH + "LegacyCheckoutMetadata.java")),
                List.of(),
                IsolatedModuleCompiler.Processing.OFF);
        // The module registers its hand-written metadata for discovery itself, exactly as a
        // module built by an older FlagZen shipped it: with the processor off there is no
        // Filer to write the service file.
        writeIntoClassOutput(apiClasses, METADATA_SERVICE, fixture("api/" + METADATA_SERVICE));
        assertNoGeneratedMetadata();
    }

    @And("that module's metadata reports version {int}, older than the version {int} the cross-module checks read")
    public void thatModulesMetadataReportsAnOlderVersion(int olderVersion, int checkedVersion) {
        assertThat(checkedVersion)
                .as("""
                        WHAT: this scenario names %d as the version the cross-module checks \
                        read, but the version those checks are defined against is %d.
                        WHY: the whole rule is 'below the checked version', so a scenario \
                        that names a different threshold is not describing the rule under \
                        test.
                        HOW: state the checked version the SPI's version-3 members belong \
                        to."""
                        .formatted(checkedVersion, CHECKED_METADATA_VERSION))
                .isEqualTo(CHECKED_METADATA_VERSION);

        FeatureMetadata<?> metadata = publishedMetadata();
        this.reportedVersion = metadata.metadataVersion();
        assertThat(reportedVersion)
                .as("""
                        WHAT: the published module's metadata reports version %d, not the %d \
                        this scenario's stimulus claims.
                        WHY: the stimulus is the whole scenario -- a target that does not \
                        report an older version is not a stale target, and the refusal this \
                        oracle expects would then be WRONG rather than missing.
                        HOW: repair the declared fixture metadata under \
                        src/test/resources/crossmodule/legacy-target/ so it reports %d; do \
                        not change production code in response to this message."""
                        .formatted(reportedVersion, olderVersion, olderVersion))
                .isEqualTo(olderVersion);
        assertThat(reportedVersion)
                .as("""
                        WHAT: the published module's metadata reports version %d, which is \
                        not below the checked version %d.
                        WHY: 'older' is the premise of the refusal. A fixture at or above \
                        the checked version would be admitted correctly, and the scenario \
                        would demand a refusal the rule does not promise.
                        HOW: repair the declared fixture metadata, not production code."""
                        .formatted(reportedVersion, CHECKED_METADATA_VERSION))
                .isLessThan(CHECKED_METADATA_VERSION);

        // The reason the version matters, observed rather than asserted by number: this
        // metadata genuinely cannot answer the facts every cross-module check reads. If a
        // fixture reported an old version while answering them, the refusal would be
        // refusing a target that could in fact be checked.
        assertThat(metadata.declaredVariantValues())
                .as("""
                        WHAT: the published module's metadata DOES report its declared \
                        variant values, although it reports version %d.
                        WHY: the refusal exists because a pre-version-%d target cannot report \
                        them; a fixture that does report them makes the scenario demand a \
                        refusal for a target that is checkable after all.
                        HOW: repair the declared fixture metadata so it overrides none of \
                        the version-%d members."""
                        .formatted(reportedVersion, CHECKED_METADATA_VERSION, CHECKED_METADATA_VERSION))
                .isEmpty();
        assertThat(metadata.valueType())
                .as("""
                        WHAT: the published module's metadata DOES report its declared value \
                        type, although it reports version %d.
                        WHY: the value type is one of the facts the cross-module checks read; \
                        a fixture that reports it is not the shape this refusal is for.
                        HOW: repair the declared fixture metadata so it overrides none of \
                        the version-%d members."""
                        .formatted(reportedVersion, CHECKED_METADATA_VERSION))
                .isEmpty();
    }

    @And("the module {string} contributes the variant {string} for the value {string} of {string}")
    public void theModuleContributesTheVariantForTheValueOf(String module, String variantClass,
                                                            String value, String key) {
        assertThat(key)
                .as("""
                        WHAT: this step contributes to flag '%s', but the published module \
                        under test owns flag '%s'.
                        WHY: a contribution aimed at another flag targets another feature, \
                        and the stale-target rule would never be reached.
                        HOW: name the published module's own flag key."""
                        .formatted(key, flagKey))
                .isEqualTo(flagKey);
        Path classes = compiler().compile("legacy-impl-" + module,
                Map.of(IMPL_PACKAGE_PATH + variantClass + ".java",
                        fixture("impl/" + IMPL_PACKAGE_PATH + variantClass + ".java")),
                List.of(apiClasses),
                IsolatedModuleCompiler.Processing.ON);
        // Substrate check, not a product observation: if this module's compilation produced
        // no contribution at all there is nothing for admission to judge, and a silent
        // start would look like an over-permissive product rather than an empty stimulus.
        assertThat(classes.resolve(CONTRIBUTION_SERVICE))
                .as("""
                        WHAT: compiling the contributing module '%s' produced no \
                        VariantContribution registration, so this scenario has no \
                        contribution to be judged.
                        WHY: this is a failure of the oracle's own fixture substrate, not an \
                        observation about the product -- without a contribution on the \
                        classpath, startup has nothing to refuse and the scenario would \
                        report the product's silence as a defect.
                        HOW: repair the acceptance support and the declared fixture source \
                        for %s; do not change production code in response to this \
                        message."""
                        .formatted(module, variantClass))
                .exists();
        contributorClasspath.add(classes);
        contributedClassNames.add(variantClass);
    }

    @And("no module contributes a variant of {string}")
    public void noModuleContributesAVariantOf(String key) {
        assertThat(contributorClasspath)
                .as("""
                        WHAT: %d contributing module(s) were compiled for a scenario that \
                        claims none contributes to '%s'.
                        WHY: this scenario is the over-refusal guard -- it observes that a \
                        feature compiled by an older FlagZen keeps working while nothing \
                        targets it. A contribution present here would make its green \
                        meaningless.
                        HOW: do not precede this step with a contributing module."""
                        .formatted(contributorClasspath.size(), key))
                .isEmpty();
    }

    @When("the application starts over those modules")
    public void theApplicationStartsOverThoseModules() {
        startOver(contributorClasspath);
    }

    /**
     * Starts the application over the published module plus the contributing modules in
     * the given class-path order, and records what startup did.
     *
     * @param contributors contributing modules' class outputs, in the order the class
     *                     path is to carry them
     */
    private void startOver(List<Path> contributors) {
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        List<Path> classpath = new ArrayList<>();
        classpath.add(apiClasses);
        classpath.addAll(contributors);
        compiler().installAsContextClassLoader(List.copyOf(classpath));
        dispatcher = null;
        caughtException = null;
        try {
            dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        } catch (Exception e) {
            caughtException = e;
        }
    }

    @Then("startup is refused before the application is handed a feature proxy")
    public void startupIsRefusedBeforeTheApplicationIsHandedAFeatureProxy() {
        assertThat(caughtException)
                .as("""
                        WHAT: startup completed and handed the application %s, instead of \
                        refusing a contribution aimed at a feature whose metadata reports \
                        version %d.
                        WHY: this is the behaviour's whole point, and the alternative is \
                        measurable rather than theoretical: admitting the contribution \
                        merges it with NONE of the cross-module checks run -- its value is \
                        never matched against the feature's declared values, its key is \
                        never matched against the declared value type, and on a \
                        condition-ordered feature it is dropped from dispatch without a \
                        word. The operator's real defect is a half-finished upgrade, and \
                        they learn nothing about it.
                        HOW: while the catalog is built, refuse every discovered variant \
                        contribution whose target feature's metadata reports a version below \
                        %d, and raise FlagZenException from the catalog before any proxy is \
                        created."""
                        .formatted(describeOutcome(), reportedVersion, CHECKED_METADATA_VERSION))
                .isNotNull()
                .isInstanceOf(FlagZenException.class);
        assertThat(caughtException)
                .as("""
                        WHAT: the failure is an UnmatchedVariantException -- the per-dispatch \
                        symptom -- not a startup refusal: %s
                        WHY: this is the discriminator between the promised behaviour and a \
                        consequence that surfaces later. A failure raised when some flag \
                        value happens to be dispatched names the flag value, not the stale \
                        module, and arrives after the application is already serving.
                        HOW: decide admission while the catalog is built, not on the dispatch \
                        path."""
                        .formatted(caughtException.getMessage()))
                .isNotInstanceOf(UnmatchedVariantException.class);
        assertThat(dispatcher)
                .as("""
                        WHAT: a dispatcher was handed to the application even though startup \
                        was refused.
                        WHY: a refusal that still yields a usable dispatcher is not a \
                        refusal; the application would run on a catalog already known to \
                        carry an unverifiable contribution.
                        HOW: let the FlagZenException propagate out of the dispatcher \
                        construction so no proxy object ever exists.""")
                .isNull();
    }

    @And("the refusal names the flag key {string} and the feature interface {string}")
    public void theRefusalNamesTheFlagKeyAndTheFeatureInterface(String key, String featureInterface) {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not name both the flag key '%s' and the \
                        feature interface '%s'. It said:
                        %s
                        WHY: the operator has to find one stale module in a classpath of \
                        many. The flag key is what they search their configuration for; the \
                        fully qualified interface is what locates the module they must \
                        recompile. Neither alone identifies the work.
                        HOW: name the flag key and the fully qualified feature interface in \
                        the refusal."""
                        .formatted(key, featureInterface, refusalMessage()))
                .contains(key)
                .contains(featureInterface);
    }

    @And("the refusal names the contributing class {string} from the other module")
    public void theRefusalNamesTheContributingClassFromTheOtherModule(String variantClass) {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not name the contributing class %s. It said:
                        %s
                        WHY: the stale feature alone does not describe the defect -- there \
                        are two ways out, and which one applies depends on the contribution. \
                        Without the contributing class the operator cannot find the module \
                        that is asking for something the target cannot support.
                        HOW: name the contributing class, and when several contribute, all of \
                        them sorted, so the message is byte-identical whatever order the \
                        classpath is read in."""
                        .formatted(variantClass, refusalMessage()))
                .contains(variantClass);
    }

    @And("one single refusal accounts for both contributions rather than stopping at the first")
    public void oneSingleRefusalAccountsForBothContributions() {
        // POPULATION of the conservation check below, named rather than assumed: the
        // contributions this scenario actually put on the class path. A message naming
        // "both" is only meaningful against a known denominator.
        assertThat(contributedClassNames)
                .as("""
                        WHAT: this scenario compiled %d contributing module(s), not the two \
                        it is about.
                        WHY: this is a failure of the oracle's own substrate -- the \
                        one-pass, all-problems-at-once promise cannot be observed with \
                        fewer than two problems to collect.
                        HOW: precede this step with two contributing modules; do not change \
                        production code in response to this message."""
                        .formatted(contributedClassNames.size()))
                .hasSize(2);

        String message = refusalMessage();

        // ONE refusal: not a first problem thrown while a second waits behind it, and not
        // a chain of refusals wrapped in each other.
        assertThat(secondaryRefusals())
                .as("""
                        WHAT: startup raised more than one refusal -- the extra one(s) being \
                        %s. The first said:
                        %s
                        WHY: the operator is fixing a half-finished upgrade, and every stale \
                        target they have is independently actionable. A refusal that stops at \
                        the first problem makes them recompile, restart, and meet the next \
                        one -- one round trip per stale module -- instead of seeing the whole \
                        job at once.
                        HOW: collect EVERY stale-target problem while the catalog is built \
                        and raise ONE FlagZenException listing them all."""
                        .formatted(secondaryRefusals(), message))
                .isEmpty();

        // CONSERVATION: the parts sum back to the whole -- every contribution in the
        // population above is accounted for in that single message, none silently dropped.
        assertThat(message)
                .as("""
                        WHAT: the single refusal does not account for all %d contributions \
                        %s. It said:
                        %s
                        WHY: one message that names only some of the stale contributions is \
                        the same defect as stopping at the first, just harder to notice: the \
                        operator fixes what they were told about, restarts, and is refused \
                        again for a problem that was already known.
                        HOW: list every refused contribution in the one refusal, each \
                        independently actionable."""
                        .formatted(contributedClassNames.size(), contributedClassNames, message))
                .contains(contributedClassNames);
    }

    @And("the refusal names {string} before {string}, sorted, opposite to the order the classpath carries them")
    public void theRefusalNamesTheContributorsInSortedOrder(String firstSorted, String secondSorted) {
        // Premise of the whole observation, checked rather than assumed: the class path
        // carries these two in the OPPOSITE order. Without that opposition a refusal that
        // merely echoed discovery order would satisfy the sorted-order assertion by
        // accident, and the scenario could not fail for the reason it exists.
        assertThat(contributedClassNames)
                .as("""
                        WHAT: the class path carries the contributions as %s, which is not \
                        the reverse of the sorted order [%s, %s] this step asserts.
                        WHY: this is a failure of the oracle's own substrate. The promise is \
                        that the message does not depend on class-path order; observing it \
                        against a class path that already happens to be in sorted order \
                        would prove nothing.
                        HOW: declare the contributing modules in the order that is the \
                        reverse of their sorted class names; do not change production code in \
                        response to this message."""
                        .formatted(contributedClassNames, firstSorted, secondSorted))
                .containsExactly(secondSorted, firstSorted);

        String message = refusalMessage();
        assertThat(message.indexOf(firstSorted))
                .as("""
                        WHAT: the refusal names '%s' after '%s', although sorted order puts \
                        '%s' first. It said:
                        %s
                        WHY: the message is read, diffed and pasted into tickets by people \
                        and by CI. Ordering it by whatever order the class path was read in \
                        makes the same two stale modules produce two different texts on two \
                        machines, and a diff that moves with the environment is not evidence.
                        HOW: sort the refused contributions by contributing class name before \
                        rendering them."""
                        .formatted(firstSorted, secondSorted, firstSorted, message))
                .isLessThan(message.indexOf(secondSorted));
    }

    @And("starting again with the contributing modules in the opposite classpath order is refused with a byte-identical message")
    public void startingAgainInTheOppositeOrderIsRefusedIdentically() {
        String firstMessage = refusalMessage();

        List<Path> reversed = new ArrayList<>(contributorClasspath);
        Collections.reverse(reversed);
        startOver(reversed);

        assertThat(caughtException)
                .as("""
                        WHAT: with the SAME two contributing modules in the opposite \
                        class-path order, startup was not refused at all -- it handed the \
                        application %s. In the first order it was refused with:
                        %s
                        WHY: java.util.ServiceLoader's provider order follows the class path, \
                        which differs between a developer's machine, a shaded jar and CI. A \
                        refusal that depends on it is a refusal that disappears somewhere.
                        HOW: decide admission per (contribution, target) pair over the whole \
                        discovered set, with no rule that depends on which provider was seen \
                        first."""
                        .formatted(describeOutcome(), firstMessage))
                .isNotNull()
                .isInstanceOf(FlagZenException.class);
        assertThat(caughtException.getMessage())
                .as("""
                        WHAT: the same two stale contributions produced two DIFFERENT refusal \
                        texts depending on class-path order.
                        First order said:
                        %s
                        Opposite order said:
                        %s
                        WHY: byte-identical is the promise, not merely 'equivalent'. These \
                        messages are compared across runs and environments -- in CI logs, in \
                        tickets, in golden output. A text that reorders with the class path \
                        reports a change where nothing changed.
                        HOW: render the refused contributions from a sorted list, so the \
                        message is a function of WHAT is wrong and never of the order it was \
                        discovered in."""
                        .formatted(firstMessage, caughtException.getMessage()))
                .isEqualTo(firstMessage);
    }

    /**
     * Refusals raised BESIDE the one startup reported -- suppressed on it, or wrapped
     * inside it as a cause. Either shape means the catalog stopped at a problem instead of
     * collecting them all into one.
     *
     * @return messages of the additional refusals, empty when exactly one was raised
     */
    private List<String> secondaryRefusals() {
        List<String> extra = new ArrayList<>();
        for (Throwable suppressed : caughtException.getSuppressed()) {
            extra.add(suppressed.getClass().getSimpleName() + ": " + suppressed.getMessage());
        }
        for (Throwable cause = caughtException.getCause(); cause != null; cause = cause.getCause()) {
            if (cause instanceof FlagZenException) {
                extra.add(cause.getClass().getSimpleName() + ": " + cause.getMessage());
            }
        }
        return extra;
    }

    @And("the refusal reports that the target's metadata is version {int}")
    public void theRefusalReportsTheVersionTheTargetReported(int reported) {
        String message = refusalMessage();
        assertThat(message)
                .as("""
                        WHAT: the refusal does not report the version the target actually \
                        reported ('version %d'). It said:
                        %s
                        WHY: this is the measured fact the refusal rests on. Without it the \
                        operator cannot tell this refusal from any other admission problem, \
                        nor confirm afterwards that their recompile changed the thing that \
                        was wrong.
                        HOW: report the version the target's metadata reported, as \
                        'version %d'. The remedy is asserted separately, as an action on the \
                        owning module -- deliberately NOT as a release number, which this \
                        oracle must never pin."""
                        .formatted(reported, message, reported))
                .containsIgnoringCase("version " + reported);
    }

    @And("the refusal says the target can report neither its declared variant values nor its value type")
    public void theRefusalSaysWhatTheTargetCannotReport() {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not say which facts the target cannot report. \
                        It said:
                        %s
                        WHY: this is the WHY of the message. A version number is a symptom; \
                        what makes the refusal reasonable rather than arbitrary is that the \
                        target genuinely cannot state its declared variant values or its \
                        value type, and those are precisely what the cross-module checks \
                        read.
                        HOW: state both facts the target cannot report. Each must be a \
                        phrase the operator can recognise, not a bare word: assert on \
                        'declared variant values' and 'value type'."""
                        .formatted(refusalMessage()))
                // Discriminating multi-word phrases: 'values' and 'type' occur throughout
                // ordinary diagnostic prose and would pass on a message stating no reason.
                .containsIgnoringCase("declared variant values")
                .containsIgnoringCase("value type");
    }

    @And("the refusal says merging the contribution would accept it with none of the cross-module checks")
    public void theRefusalSaysMergingWouldSkipEveryCheck() {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not say what admitting the contribution would \
                        have meant. It said:
                        %s
                        WHY: without it the refusal reads as pedantry about a version number. \
                        The operator is being stopped because the alternative is a merge \
                        that no cross-module check could look at -- that is the cost they are \
                        being spared, and it is the reason to accept the refusal rather than \
                        work around it.
                        HOW: say that merging the contribution would accept it with none of \
                        the cross-module checks run. Assert on the phrase \
                        'none of the cross-module checks'."""
                        .formatted(refusalMessage()))
                .containsIgnoringCase("none of the cross-module checks");
    }

    @And("the refusal warns that such a contribution would be silently ignored on a condition-ordered feature")
    public void theRefusalWarnsAboutTheConditionOrderedConsequence() {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not name the worst consequence of admitting \
                        the contribution. It said:
                        %s
                        WHY: 'unchecked' sounds survivable; 'silently ignored' does not, and \
                        on a condition-ordered feature that is exactly what happens -- the \
                        target's own proxy never reads the merged variant map, so the \
                        contributed variant never runs and nothing says so. An operator who \
                        is not told this will reasonably assume the refusal is \
                        over-cautious.
                        HOW: state that consequence. Assert on the phrases \
                        'silently ignored' and 'condition-ordered'."""
                        .formatted(refusalMessage()))
                .containsIgnoringCase("silently ignored")
                .containsIgnoringCase("condition-ordered");
    }

    @And("the refusal tells the operator to recompile the module owning the feature")
    public void theRefusalTellsTheOperatorToRecompileTheOwningModule() {
        assertThat(refusalMessage())
                .as("""
                        WHAT: the refusal does not tell the operator how to fix it. It said:
                        %s
                        WHY: a refusal that states only what is wrong leaves the operator to \
                        infer the remedy, and the plausible wrong inference here is to delete \
                        the contribution -- losing the behaviour they were adding -- when the \
                        actual fix is to finish the upgrade they started.
                        HOW: state the remedy as an action on the owning module: 'recompile \
                        the module owning <Feature> with FlagZen <release> or later'. This \
                        oracle asserts the phrase 'recompile the module owning' and the \
                        feature's own name, so the operator is told WHICH module -- and \
                        deliberately asserts NO release number, because the release the \
                        remedy names will change while the behaviour does not."""
                        .formatted(refusalMessage()))
                // Multi-word phrase plus the feature name: 'recompile' alone would pass on a
                // message that names no module to recompile.
                .containsIgnoringCase("recompile the module owning")
                .contains(featureName);
    }

    @Then("startup completes and the application is handed a working dispatcher")
    public void startupCompletesAndTheApplicationIsHandedAWorkingDispatcher() {
        assertThat(caughtException)
                .as("""
                        WHAT: startup was refused for a classpath where no module contributes \
                        anything: %s
                        WHY: this is the over-refusal guard, and it is the compatibility \
                        promise to every application that has not upgraded. The rule is \
                        evaluated per CONTRIBUTION, never per metadata: a feature compiled by \
                        an older FlagZen that nobody contributes to is exactly as serviceable \
                        as before. A rule keyed on the metadata instead would refuse startup \
                        for every such application.
                        HOW: reach the version check only from a discovered contribution, not \
                        from the discovered metadata."""
                        .formatted(caughtException == null ? "" : caughtException.getMessage()))
                .isNull();
        assertThat(dispatcher)
                .as("""
                        WHAT: startup returned no dispatcher for a classpath carrying no \
                        contribution at all.
                        WHY: the application cannot resolve a single feature without it.
                        HOW: return the constructed dispatcher when no contribution is \
                        refused.""")
                .isNotNull();
    }

    @And("the published module's own variant answers {string} for flag value {string}")
    public void thePublishedModulesOwnVariantAnswers(String expectedAnswer, String flagValue) {
        flags.put(flagKey, flagValue);
        Class<?> featureType = compiler().loadIsolated(
                "com.flagzen.acceptance.crossmodule.legacy." + featureName);
        try {
            Object proxy = dispatcher.resolve(featureType);
            // Through the FEATURE INTERFACE's own Method, never through the proxy's class:
            // this metadata returns a lambda, and a lambda's class is not accessible, which
            // would redden the scenario for a reason unrelated to the promise.
            Method execute = featureType.getMethod("execute");
            callResult = String.valueOf(execute.invoke(proxy));
        } catch (ReflectiveOperationException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            callResult = cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
        // The discriminator that makes the refusal scenario's silence meaningful: this
        // observation proves the isolated classpath is genuinely READ and served. Without
        // it, an implementation that never discovered these modules at all would satisfy
        // "no refusal here" exactly as well as a correct one.
        assertThat(callResult)
                .as("""
                        WHAT: the published module's own variant did not answer '%s' for flag \
                        value '%s'; the dispatch produced '%s'.
                        WHY: two things are observed here at once. The feature compiled by an \
                        older FlagZen must keep dispatching exactly as it did before -- that \
                        is the compatibility promise -- and this call is also what \
                        distinguishes 'startup read this classpath and found nothing to \
                        refuse' from 'startup never read it at all'. Both leave the refusal \
                        silent, and only one of them is correct.
                        HOW: leave a target with no contribution entirely untouched: its own \
                        variant map reaches its own proxy unchanged."""
                        .formatted(expectedAnswer, flagValue, callResult))
                .isEqualTo(expectedAnswer);
    }

    /**
     * Loads the published module's registered metadata through the public SPI, over a
     * throwaway loader: the preconditions are read before the scenario installs the
     * classpath it wants to be judged on.
     */
    private FeatureMetadata<?> publishedMetadata() {
        try (URLClassLoader loader = new URLClassLoader(
                new URL[]{apiClasses.toUri().toURL()}, getClass().getClassLoader())) {
            String metadataClass = Files.readString(apiClasses.resolve(METADATA_SERVICE)).strip();
            Object instance = loader.loadClass(metadataClass).getDeclaredConstructor().newInstance();
            return (FeatureMetadata<?>) instance;
        } catch (ReflectiveOperationException | IOException e) {
            throw new AssertionError("""
                    WHAT: the published fixture module's registered metadata could not be \
                    loaded from %s.
                    WHY: this is a failure of the oracle's own fixture substrate, not an \
                    observation about the product -- the scenario's premise about the \
                    target's reported version is unread, so no verdict may be drawn.
                    HOW: repair the declared fixture sources under \
                    src/test/resources/crossmodule/legacy-target/ and this step class; do \
                    not change production code in response to this message."""
                    .formatted(apiClasses), e);
        }
    }

    /**
     * Guards the one way this stimulus can silently stop being the shape under test: a
     * generated metadata appearing beside the hand-written one would make the scenario
     * observe the duplicate-metadata refusal instead.
     */
    private void assertNoGeneratedMetadata() {
        // POPULATION of this check: the metadata providers THIS fixture module registers,
        // read from its own service file -- not every provider the suite's classpath
        // carries. One entry, the hand-written one, is the shape an older FlagZen shipped.
        assertThat(registeredMetadataProviders())
                .as("""
                        WHAT: the published module registers %s as its metadata providers, \
                        not the single hand-written one.
                        WHY: this is a failure of the oracle's own fixture substrate. The \
                        module must have the shape an older FlagZen produced -- exactly one \
                        hand-written metadata, nothing generated. Two metadata claiming one \
                        feature type is a different refusal entirely, and the scenario would \
                        pass or fail for that reason instead.
                        HOW: compile the published module with annotation processing OFF and \
                        register only the hand-written metadata; do not change production \
                        code in response to this message."""
                        .formatted(registeredMetadataProviders()))
                .containsExactly("com.flagzen.acceptance.crossmodule.legacy.LegacyCheckoutMetadata");
        assertThat(Files.exists(apiClasses.resolve(
                API_PACKAGE_PATH + featureName + "_FlagZenMetadata.class")))
                .as("""
                        WHAT: the published module came out with GENERATED metadata beside \
                        its hand-written one.
                        WHY: this is a failure of the oracle's own fixture substrate. The \
                        module must have the shape an older FlagZen produced -- one \
                        hand-written metadata, nothing generated. Two metadata claiming one \
                        feature type is a different refusal entirely, and the scenario would \
                        pass or fail for that reason instead.
                        HOW: compile the published module with annotation processing OFF; do \
                        not change production code in response to this message.""")
                .isFalse();
    }

    /** The metadata providers the published fixture module registers for discovery. */
    private List<String> registeredMetadataProviders() {
        try {
            return Files.readAllLines(apiClasses.resolve(METADATA_SERVICE)).stream()
                    .map(String::strip)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .toList();
        } catch (IOException e) {
            throw new AssertionError(brokenFixture(METADATA_SERVICE,
                    "it could not be read from " + apiClasses), e);
        }
    }

    /** Reads one declared fixture source verbatim from the test resources. */
    private String fixture(String relativePath) {
        String resource = FIXTURES + relativePath;
        try (InputStream stream = getClass().getClassLoader().getResourceAsStream(resource)) {
            if (stream == null) {
                throw new AssertionError(brokenFixture(resource, "it is not on the test classpath"));
            }
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new AssertionError(brokenFixture(resource, "it could not be read"), e);
        }
    }

    private void writeIntoClassOutput(Path classOutput, String relativePath, String content) {
        Path target = classOutput.resolve(relativePath);
        try {
            Files.createDirectories(target.getParent());
            Files.writeString(target, content);
        } catch (IOException e) {
            throw new AssertionError(brokenFixture(relativePath, "it could not be written to " + classOutput), e);
        }
    }

    private static String brokenFixture(String resource, String what) {
        return """
                WHAT: the declared fixture file '%s' is unusable -- %s.
                WHY: this is a failure of the oracle's own fixture substrate, not an \
                observation about FlagZen's admission of contributed variants; no verdict \
                about the product may be read from it.
                HOW: repair the declared fixture sources under \
                src/test/resources/crossmodule/legacy-target/ and their paths in this step \
                class; do not change production code in response to this message."""
                .formatted(resource, what);
    }

    private String refusalMessage() {
        assertThat(caughtException)
                .as("""
                        WHAT: no refusal was raised, so there is no message to inspect.
                        WHY: this step reads the refusal the preceding Then established; \
                        reaching it with none means startup admitted the contribution.
                        HOW: raise the stale-target refusal from the catalog at startup.""")
                .isNotNull();
        return caughtException.getMessage();
    }

    private String describeOutcome() {
        return dispatcher == null ? "no dispatcher" : dispatcher.getClass().getSimpleName();
    }
}
