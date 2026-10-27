package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.UnmatchedVariantException;
import com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout;
import com.flagzen.spi.FeatureMetadata;
import com.flagzen.spi.FlagProvider;
import io.cucumber.java.After;
import io.cucumber.java.Before;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for the startup completeness report: a variant value a feature
 * DECLARES that no module on the assembled classpath implements is reported while the
 * catalog is built, before the application dispatches anything.
 *
 * <p>Composed through the public consumer surface only --
 * {@link FlagZen#dispatcher(java.util.function.Consumer)} with a step-local
 * {@link FlagProvider}, plus the published {@link FeatureMetadata} SPI to enumerate the
 * population the report's count is drawn from. No {@code com.flagzen.internal} type is
 * named: an operator meets this report through the published entry point and the JDK
 * logging the library documents, or not at all.
 *
 * <p>The report is observed as a {@code System.Logger} record on logger
 * {@code "com.flagzen"} -- the same surface the library's other startup warnings already
 * use -- captured through the JDK's default {@code java.util.logging} binding.
 */
public class CompletenessReportSteps {

    private static final String REPORT_LOGGER = "com.flagzen";

    /** The literal the report renders the found implementations behind. */
    private static final String IMPLEMENTED_MARKER = "implemented: ";

    private static final String API_PACKAGE = "com.flagzen.acceptance.crossmodule.completeness.api";
    private static final String IMPL_PACKAGE_ROOT = "com.flagzen.acceptance.crossmodule.completeness";

    /**
     * Held in a field: {@link Logger} keeps only a weak reference to a logger whose
     * name nothing else holds, and a collected logger would silently drop the handler
     * and leave every observation below reading an empty list.
     */
    private Logger reportLogger;
    private Handler reportHandler;

    /** Every record logged on {@code com.flagzen}, in the order it was logged. */
    private final List<LogRecord> captured = new ArrayList<>();

    /**
     * The records the catalog build had already logged when startup returned, snapshotted
     * BEFORE any dispatch. Every observation about the report reads this snapshot, so a
     * report emitted on first dispatch cannot satisfy it.
     */
    private final List<LogRecord> beforeFirstDispatch = new ArrayList<>();

    /** Flag values the step-local {@link FlagProvider} answers from. */
    private final Map<String, String> flags = new LinkedHashMap<>();

    private IsolatedModuleCompiler compiler;
    private final List<Path> apiClasspath = new ArrayList<>();
    private final List<Path> contributorClasspath = new ArrayList<>();

    /** Declared values per flag key, in the order the scenario declared them. */
    private final Map<String, List<String>> declaredByKey = new LinkedHashMap<>();

    /** Contributing class simple name per (flag key, variant value). */
    private final Map<String, String> variantClassByValueKey = new LinkedHashMap<>();

    /** The missing values the preceding Then step named, per flag key. */
    private final Map<String, List<String>> expectedMissingByKey = new LinkedHashMap<>();

    private FeatureDispatcher dispatcher;
    private Exception startupFailure;
    private String callResult;

    @Before("@US-XM-05")
    public void captureStartupReport() {
        captured.clear();
        beforeFirstDispatch.clear();
        reportHandler = new Handler() {
            @Override
            public void publish(LogRecord record) {
                captured.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        };
        reportLogger = Logger.getLogger(REPORT_LOGGER);
        reportLogger.addHandler(reportHandler);
    }

    @After("@US-XM-05")
    public void releaseScenarioResources() {
        if (reportLogger != null && reportHandler != null) {
            reportLogger.removeHandler(reportHandler);
        }
        reportHandler = null;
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

    // --- Given: the classpath this startup is judged on ---

    @Given("the classpath carries the feature {string} with flag key {string} declaring {int} variant values")
    public void theClasspathCarriesTheFeature(String featureName, String flagKey, int declaredCount) {
        List<String> declared = Arrays.stream(CrossModuleCheckout.Variant.values()).map(Enum::name).toList();
        declaredByKey.put(flagKey, declared);
        assertThat(declared)
                .as("""
                        WHAT: the fixture feature %s declares %s, not the %d values this \
                        oracle was written against.
                        WHY: the report's missing set and its implemented set are judged \
                        against this declared population; a different population would make \
                        every count below mean something else.
                        HOW: keep the Variant enum of \
                        com.flagzen.acceptance.crossmodule.api.CrossModuleCheckout at %d \
                        constants, or re-derive this oracle's expectations from the new ones."""
                        .formatted(featureName, declared, declaredCount, declaredCount))
                .hasSize(declaredCount);
    }

    @And("only the variant value {string} of {string} is implemented by a module on that classpath")
    public void onlyTheVariantValueIsImplemented(String implementedValue, String flagKey) {
        List<String> declared = declaredByKey.get(flagKey);
        assertThat(declared)
                .as("""
                        WHAT: '%s' is not one of the values feature %s declares (%s), so this \
                        Given does not set up the gap it claims to.
                        WHY: the report ranges over the DECLARED values; an implemented value \
                        outside that set would leave every declared value unimplemented and \
                        the scenario would observe a different rule.
                        HOW: name a value the feature's Variant enum declares."""
                        .formatted(implementedValue, flagKey, declared))
                .contains(implementedValue);
        // Fixture fact, measured rather than assumed: the feature's own module compiles no
        // @Variant at all, so the only implementation of any declared value on this
        // classpath is the one the separate impl module contributes.
        assertThat(implementingClassNames())
                .as("""
                        WHAT: the modules on this classpath implement %s for feature %s, not \
                        the single value '%s' this scenario is judged on.
                        WHY: the report must name exactly the declared values left \
                        unimplemented; with a different set implemented, the expected missing \
                        values below would be wrong and the scenario would pass or fail for \
                        the wrong reason.
                        HOW: keep flagzen-acceptance-tests/fixtures-impl-a as the only module \
                        contributing a variant of CrossModuleCheckout."""
                        .formatted(implementingClassNames().keySet(), flagKey, implementedValue))
                .containsOnlyKeys(implementedValue);
    }

    @Given("a published feature module declares the variant values {string} for flag key {string} in that order")
    public void aPublishedFeatureModuleDeclares(String values, String flagKey) {
        List<String> declared = splitValues(values);
        declaredByKey.put(flagKey, declared);
        apiClasspath.add(compileApiModule(flagKey, declared, null));
    }

    @And("that feature module ships {string} as its own default variant, leaving {string} to no module")
    public void thatFeatureModuleShipsItsOwnDefaultVariant(String defaultValue, String uncoveredValue) {
        String flagKey = lastDeclaredKey();
        List<String> declared = declaredByKey.get(flagKey);
        assertThat(declared)
                .as("""
                        WHAT: '%s' is not among the declared values of %s (%s), so this Given \
                        leaves nothing unimplemented.
                        WHY: the silence this scenario observes is only meaningful while a \
                        declared value genuinely has no implementation; without one, a report \
                        would be wrong for an unrelated reason.
                        HOW: name a declared value no module implements."""
                        .formatted(uncoveredValue, flagKey, declared))
                .contains(uncoveredValue);
        // The default variant must live in the feature's OWN module: a default is baked
        // into that module's generated metadata, and a contribution from another module
        // carries no notion of a default. Recompiled rather than appended, so the api
        // module on the classpath is the one that ships the default.
        apiClasspath.clear();
        apiClasspath.add(compileApiModule(flagKey, declared, defaultValue));
    }

    @And("the module {string} implements the variant value {string} of {string}")
    public void theModuleImplementsTheVariantValue(String module, String value, String flagKey) {
        List<String> declared = declaredByKey.get(flagKey);
        assertThat(declared)
                .as("""
                        WHAT: '%s' is not among the values %s declares (%s).
                        WHY: a contributed value outside the declared set is refused at \
                        startup by the admission rule, so this scenario would observe a \
                        refusal instead of a completeness report.
                        HOW: implement a value the feature declares."""
                        .formatted(value, flagKey, declared))
                .contains(value);
        String featureName = featureNameFor(flagKey);
        String packageName = IMPL_PACKAGE_ROOT + "." + module;
        String className = capitalize(module) + featureName;
        variantClassByValueKey.put(flagKey + "/" + value, className);
        Path classes = compiler().compile("impl-" + flagKey + "-" + module,
                Map.of(packageName.replace('.', '/') + "/" + className + ".java",
                        variantSource(packageName, featureName, className, value, false)),
                List.copyOf(apiClasspath));
        contributorClasspath.add(classes);
    }

    // --- When: one startup, its report read before anything dispatches ---

    @When("the application starts and its startup report is collected before any dispatch")
    public void theApplicationStarts() {
        startApplication();
    }

    @When("the application starts over those modules and its startup report is collected before any dispatch")
    public void theApplicationStartsOverThoseModules() {
        List<Path> classpath = new ArrayList<>(apiClasspath);
        classpath.addAll(contributorClasspath);
        // Additive, never substitutive: the suite's own classpath stays visible, which is
        // what lets the silence scenarios read an incomplete feature's report from the
        // SAME startup as their discriminator.
        compiler().installAsContextClassLoader(List.copyOf(classpath));
        startApplication();
    }

    private void startApplication() {
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        try {
            dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        } catch (Exception e) {
            startupFailure = e;
        }
        // Snapshot taken here, before any resolve or call: everything asserted about the
        // report is asserted about what startup alone had already said.
        beforeFirstDispatch.addAll(captured);
    }

    // --- Then: the report ---

    @Then("exactly {int} completeness report is logged for the whole catalog build")
    public void exactlyNCompletenessReportsAreLogged(int expectedCount) {
        assertStartupSucceeded();
        assertThat(reports())
                .as("""
                        WHAT: this catalog build logged %d report(s), not the %d the promise \
                        names. It logged:
                        %s
                        WHY: the counted population is the startup records that carry the \
                        report's own marker '%s', drawn against every feature the startup \
                        discovered: %s. Exactly one of them leaves a declared value \
                        unimplemented, so one report is the whole promise -- none means the \
                        gap is still only discoverable by dispatching it, and more than one \
                        means a feature with nothing to report was reported anyway.
                        HOW: fold the declared values against the MERGED variant map once per \
                        feature while the catalog is built, and log one WARNING for each \
                        feature that is genuinely incomplete."""
                        .formatted(reports().size(), expectedCount, renderReports(),
                                IMPLEMENTED_MARKER, discoveredFlagKeys()))
                .hasSize(expectedCount);
    }

    @And("metadata that reports no declared variant values at all is skipped without a record")
    public void metadataWithoutDeclaredValuesIsSkipped() {
        // declaredVariantValues() is Optional<List<String>>: an EMPTY Optional means the
        // metadata reports nothing about declared values (pre-1.2.0 generation, or a
        // hand-written fixture), which is precisely the "not reported" group this step
        // observes. isEmpty() here is Optional.isEmpty, read for that meaning only; every
        // step that needs the VALUES reads them with orElse(List.of()).
        List<String> skipped = discoveredMetadata().stream()
                .filter(metadata -> metadata.declaredVariantValues().isEmpty())
                .map(FeatureMetadata::flagKey)
                .toList();
        // The group is named from the classpath itself rather than assumed, so this
        // observation cannot pass vacuously on a classpath that happens to carry none.
        assertThat(skipped)
                .as("""
                        WHAT: no feature on this classpath reports an absent declared-value \
                        list, so the skip rule is unobserved here. Discovered: %s
                        WHY: metadata generated before FlagZen 1.2.0, and the hand-written \
                        metadata this suite carries, report nothing about declared values. \
                        Without such a feature present, this scenario cannot tell a rule that \
                        skips them from one that has never met one.
                        HOW: keep the hand-written acceptance fixture metadata on this \
                        classpath; it is the oracle's only sample of that group."""
                        .formatted(discoveredFlagKeys()))
                .isNotEmpty();
        for (String skippedKey : skipped) {
            assertThat(reportsNaming(skippedKey))
                    .as("""
                            WHAT: feature '%s', whose metadata reports no declared variant \
                            values, was reported about anyway. The reports said:
                            %s
                            WHY: an empty declared list means the runtime does not KNOW what \
                            the feature declares. Warning about it tells the operator values \
                            are missing when none is known to be -- a fact the runtime does \
                            not hold -- and it would fire for every module still compiled \
                            against an older FlagZen.
                            HOW: skip a feature whose metadata reports no declared values, \
                            with no record at all."""
                            .formatted(skippedKey, renderReports()))
                    .isEmpty();
        }
    }

    @And("the features {string}, which a module does implement completely, are not reported either")
    public void completeFeaturesAreNotReported(String flagKeys) {
        // Same Optional, read for its VALUES here: orElse(List.of()) collapses the absent
        // case to "nothing known", which the assertion below then rejects as belonging to
        // the skipped group rather than to this no-false-positive group.
        for (String flagKey : splitValues(flagKeys)) {
            List<String> declared = discoveredMetadata().stream()
                    .filter(metadata -> metadata.flagKey().equals(flagKey))
                    .findFirst()
                    .orElseThrow(() -> new AssertionError("""
                            WHAT: no feature with flag key '%s' was discovered on this \
                            classpath. Discovered: %s
                            WHY: this step is the no-false-positive half of the report's \
                            promise and needs a COMPLETE generated feature to observe it on; \
                            with none present it would pass vacuously.
                            HOW: keep the fixture feature declaring '%s', and its \
                            implementation, on the acceptance classpath."""
                            .formatted(flagKey, discoveredFlagKeys(), flagKey)))
                    .declaredVariantValues()
                    .orElse(List.of());
            assertThat(declared)
                    .as("""
                            WHAT: feature '%s' reports no declared variant values, so it \
                            belongs to the skipped group and says nothing about false \
                            positives.
                            WHY: the point of this step is a feature whose declared values the \
                            runtime KNOWS and finds entirely implemented -- the only shape \
                            that can distinguish "reports real gaps" from "reports every \
                            generated feature".
                            HOW: keep this fixture generated by the annotation processor."""
                            .formatted(flagKey))
                    .isNotEmpty();
            assertThat(reportsNaming(flagKey))
                    .as("""
                            WHAT: feature '%s', every declared value of which a module \
                            implements, was reported as incomplete. The reports said:
                            %s
                            WHY: a report about a feature with no gap is a false alarm, and \
                            false alarms are how an operator learns to ignore the true one \
                            this value exists to raise.
                            HOW: report a feature only when a declared value is absent from \
                            the MERGED variant map."""
                            .formatted(flagKey, renderReports()))
                    .isEmpty();
        }
    }

    @And("the report for {string} names the feature {string}")
    public void theReportNamesTheFeature(String flagKey, String qualifiedFeatureName) {
        assertThat(reportFor(flagKey))
                .as("""
                        WHAT: the report for flag '%s' does not name the feature interface \
                        %s. It said:
                        %s
                        WHY: the operator fixes this by editing a type, not a flag key; a \
                        report that names only the key leaves them searching a classpath of \
                        many modules for which interface declares it.
                        HOW: name the feature's fully qualified interface name in the \
                        report."""
                        .formatted(flagKey, qualifiedFeatureName, reportFor(flagKey)))
                .contains(qualifiedFeatureName);
    }

    @And("the report for {string} names {string} as the declared values no module implements")
    public void theReportNamesTheMissingValues(String flagKey, String values) {
        List<String> missing = splitValues(values);
        expectedMissingByKey.put(flagKey, missing);
        String gapSection = gapSectionOf(flagKey);
        assertThat(gapSection)
                .as("""
                        WHAT: the report for flag '%s' does not name every declared value left \
                        unimplemented (%s). Before '%s' it said:
                        %s
                        WHY: these are exactly the values that will fail to dispatch; a report \
                        that names the feature but not the values tells the operator a gap \
                        exists without telling them which one to close.
                        HOW: name each declared value with no implementation in the merged \
                        catalog."""
                        .formatted(flagKey, missing, IMPLEMENTED_MARKER, gapSection))
                .contains(missing);
        for (String implemented : implementedValuesIn(flagKey)) {
            assertThat(gapSection)
                    .as("""
                            WHAT: the report for flag '%s' names the IMPLEMENTED value '%s' \
                            among the values no module implements. Before '%s' it said:
                            %s
                            WHY: a report that lists an implemented value as missing sends the \
                            operator to write a @Variant that already exists, and makes the \
                            report useless as a list of work.
                            HOW: subtract the merged variant map's keys from the declared \
                            values before rendering the gap."""
                            .formatted(flagKey, implemented, IMPLEMENTED_MARKER, gapSection))
                    .doesNotContain(implemented);
        }
    }

    @And("the report for {string} lists those values in the feature's declaration order")
    public void theReportListsThoseValuesInDeclarationOrder(String flagKey) {
        List<String> missing = expectedMissingByKey.get(flagKey);
        assertThat(missing)
                .as("""
                        WHAT: no expected missing values were established for flag '%s', so \
                        there is no sequence whose order can be read.
                        WHY: this step reads the list the preceding Then named.
                        HOW: precede this step with the step naming the unimplemented \
                        values."""
                        .formatted(flagKey))
                .isNotNull()
                .hasSizeGreaterThan(1);
        String gapSection = gapSectionOf(flagKey);
        for (int index = 1; index < missing.size(); index++) {
            assertThat(gapSection.indexOf(missing.get(index)))
                    .as("""
                            WHAT: the report for flag '%s' lists the unimplemented values out \
                            of the feature's declaration order: '%s' is expected to follow \
                            '%s'. Expected sequence %s. Before '%s' it said:
                            %s
                            WHY: declaration order is the order the operator reads in the \
                            feature's own Variant enum, and the only order that is a function \
                            of the source rather than of a map's iteration or an alphabetical \
                            sort. This feature declares its values in an order alphabetical \
                            sorting does NOT reproduce, so a sorted or hash-ordered render \
                            fails here and the claim is genuinely falsifiable.
                            HOW: carry the declared values as the ordered list the metadata \
                            reports and filter it, preserving that order."""
                            .formatted(flagKey, missing.get(index), missing.get(index - 1),
                                    missing, IMPLEMENTED_MARKER, gapSection))
                    .isGreaterThan(gapSection.indexOf(missing.get(index - 1)));
        }
    }

    @And("the report for {string} reports {string} as what the assembled catalog did find")
    public void theReportReportsWhatTheCatalogFound(String flagKey, String implementedClause) {
        assertThat(reportFor(flagKey))
                .as("""
                        WHAT: the report for flag '%s' does not state '%s'. It said:
                        %s
                        WHY: this is the discriminator between a report computed from the \
                        ASSEMBLED catalog and one computed from the feature's own metadata. \
                        This feature's own generated variant map is empty -- every \
                        implementation arrives from another module -- so a report that read \
                        the raw metadata would name all three values missing and state an \
                        empty implemented list. It would be wrong in exactly the case this \
                        whole feature exists for.
                        HOW: compute the report after the contributions are merged, and \
                        render the merged map's declared keys behind '%s'."""
                        .formatted(flagKey, implementedClause, reportFor(flagKey), IMPLEMENTED_MARKER))
                .contains(implementedClause);
    }

    @And("the reported missing and implemented values together account for all {int} values the feature declares")
    public void theReportedValuesAccountForEveryDeclaredValue(int declaredCount) {
        String flagKey = reportedKeyOf(declaredCount);
        List<String> declared = declaredByKey.get(flagKey);
        String report = reportFor(flagKey);
        String gapSection = gapSectionOf(flagKey);
        String implementedSection = report.substring(report.indexOf(IMPLEMENTED_MARKER));
        Set<String> named = new LinkedHashSet<>();
        List<String> inBoth = new ArrayList<>();
        for (String value : declared) {
            boolean missing = gapSection.contains(value);
            boolean implemented = implementedSection.contains(value);
            if (missing && implemented) {
                inBoth.add(value);
            }
            if (missing || implemented) {
                named.add(value);
            }
        }
        // PARTITION over the declared population: the two halves must sum back to it, and
        // must not overlap. A report that silently drops a declared value from both halves
        // is the exact defect this conservation law catches.
        assertThat(named)
                .as("""
                        WHAT: the report for flag '%s' accounts for %s, not for all %d values \
                        the feature declares (%s). It said:
                        %s
                        WHY: the declared values are the whole the report partitions into \
                        "missing" and "implemented". A value that appears in neither half has \
                        silently vanished from the operator's view, and they will meet it as \
                        a failing dispatch with no warning ever issued.
                        HOW: partition the full declared list, so every declared value lands \
                        in exactly one half of the report."""
                        .formatted(flagKey, named, declaredCount, declared, report))
                .containsExactlyInAnyOrderElementsOf(declared);
        assertThat(inBoth)
                .as("""
                        WHAT: the report for flag '%s' names %s as BOTH unimplemented and \
                        implemented. It said:
                        %s
                        WHY: the two halves are meant to be disjoint; a value in both tells \
                        the operator opposite things about the same value in one sentence.
                        HOW: derive the missing half as the declared values minus the merged \
                        map's keys, and the implemented half as their complement."""
                        .formatted(flagKey, inBoth, report))
                .isEmpty();
    }

    @And("the report for {string} tells the operator how to close the gap")
    public void theReportTellsTheOperatorHowToCloseTheGap(String flagKey) {
        assertThat(reportFor(flagKey))
                .as("""
                        WHAT: the report for flag '%s' does not tell the operator what to do \
                        about the gap. It said:
                        %s
                        WHY: a warning that states only what is missing leaves the operator to \
                        infer the remedy, and here there are three legitimate ones -- only \
                        they know which was intended. A warning they cannot act on is a \
                        warning they learn to ignore.
                        HOW: state all three remedies in phrases the operator can act on, not \
                        bare verbs: assert on '@Variant in any module', '@DefaultVariant' and \
                        'remove the value from the Variant enum'. Single common words such as \
                        'add' or 'remove' match incidental prose and would pass on a report \
                        that states no remedy at all."""
                        .formatted(flagKey, reportFor(flagKey)))
                .containsIgnoringCase("@Variant in any module")
                .containsIgnoringCase("@DefaultVariant")
                .containsIgnoringCase("remove the value from the Variant enum");
    }

    @And("the report is a warning and startup still hands the application a dispatcher")
    public void theReportIsAWarningAndStartupSucceeds() {
        assertThat(reportRecords())
                .as("""
                        WHAT: the startup report was not logged at WARNING. It was logged at: \
                        %s
                        WHY: WARNING is what reaches an operator's default logging \
                        configuration while leaving the application running. INFO or FINE \
                        would make the gap invisible in exactly the deployments that need it; \
                        SEVERE would claim a refusal this value does not make.
                        HOW: log the report through System.Logger("com.flagzen") at \
                        Level.WARNING."""
                        .formatted(reportRecords().stream().map(r -> r.getLevel().getName()).toList()))
                // Non-empty first: allMatch over an empty population is vacuously true, so
                // "logged at WARNING" would be satisfied by logging nothing at all.
                .isNotEmpty()
                .allMatch(record -> record.getLevel() == Level.WARNING);
        assertThat(startupFailure)
                .as("""
                        WHAT: startup was refused for an incomplete feature: %s
                        WHY: this value REPORTS the gap and lets the application start. \
                        Refusing here would stop every application that has a declared value \
                        awaiting implementation, which is not what was agreed.
                        HOW: log the report and continue building the catalog."""
                        .formatted(startupFailure == null ? "" : startupFailure.getMessage()))
                .isNull();
        assertThat(dispatcher)
                .as("""
                        WHAT: startup produced no dispatcher.
                        WHY: the application cannot resolve a single feature without one, and \
                        the report is purely additive -- it must change nothing about what \
                        startup hands back.
                        HOW: return the constructed dispatcher after logging the report.""")
                .isNotNull();
    }

    @And("dispatching the unimplemented value {string} still fails with the unchanged unmatched-variant refusal")
    public void dispatchingTheUnimplementedValueStillFails(String flagValue) {
        flags.put("cross-module-checkout", flagValue);
        try {
            callResult = dispatcher.resolve(CrossModuleCheckout.class).execute();
        } catch (Exception e) {
            callResult = null;
            assertThat(e)
                    .as("""
                            WHAT: dispatching the reported-missing value '%s' failed with \
                            something other than the per-dispatch refusal: %s
                            WHY: the report is additive. It must not change what dispatch does \
                            with a value no module implements -- that behaviour belongs to the \
                            feature's declared fallback strategy and is unchanged by this \
                            value.
                            HOW: emit the report at catalog build and leave the merged map and \
                            the proxy's unmatched branch exactly as they were."""
                            .formatted(flagValue, e))
                    .isInstanceOf(UnmatchedVariantException.class);
            assertThat(e.getMessage())
                    .as("""
                            WHAT: the dispatch refusal no longer names the unmatched value \
                            '%s'. It said: %s
                            WHY: the startup report must leave the existing refusal intact; a \
                            changed refusal would be a second, unagreed behaviour change \
                            riding along with this one.
                            HOW: leave UnmatchedVariantException's construction untouched."""
                            .formatted(flagValue, e.getMessage()))
                    .contains(flagValue);
            return;
        }
        assertThat(callResult)
                .as("""
                        WHAT: dispatching the value '%s', which the startup report named as \
                        implemented by no module, returned '%s' instead of refusing.
                        WHY: the report tells the operator this value has no implementation. \
                        If it dispatches anyway, the report is a lie and some other variant is \
                        serving traffic for a value nobody wrote.
                        HOW: report the gap without touching the merged variant map."""
                        .formatted(flagValue, callResult))
                .isNull();
    }

    @And("that dispatch added no further completeness report, leaving {int} for the one catalog build")
    public void thatDispatchAddedNoFurtherReport(int expectedCount) {
        List<String> afterDispatch = captured.stream()
                .map(CompletenessReportSteps::renderedMessageOf)
                .filter(message -> message.contains(IMPLEMENTED_MARKER))
                .toList();
        assertThat(afterDispatch)
                .as("""
                        WHAT: after the dispatch this scenario performed, %d completeness \
                        report(s) had been logged, not the %d the catalog build alone \
                        produced. Altogether:
                        %s
                        WHY: the report is bound to ONE catalog build. A report that also \
                        fires on dispatch would repeat the same gap once per call in \
                        production, burying the startup record it exists to be, and would \
                        make the report's cost proportional to traffic rather than to \
                        startups.
                        HOW: fold declared values against the merged map once, while the \
                        catalog is built, and log from there only -- never from the dispatch \
                        path."""
                        .formatted(afterDispatch.size(), expectedCount,
                                afterDispatch.isEmpty() ? "(nothing at all)"
                                        : String.join("\n---\n", afterDispatch)))
                .hasSize(expectedCount);
    }

    // --- Then: silence, and its discriminator ---

    @Then("no completeness report is logged for {string}")
    public void noCompletenessReportIsLoggedFor(String flagKey) {
        assertStartupSucceeded();
        assertThat(reportsNaming(flagKey))
                .as("""
                        WHAT: flag '%s' was reported as incomplete, though nothing about it is \
                        incomplete for this rule. It said:
                        %s
                        WHY: a report for a feature every module between them completes -- or \
                        one that falls back to its own default variant -- is a false alarm, \
                        and false alarms are how an operator learns to ignore the true ones. \
                        The default-variant case mirrors the compile-time rule exactly: a \
                        feature with a default is never warned about an unimplemented declared \
                        value, because the default answers for it.
                        HOW: skip a feature whose declared values are all present in the \
                        MERGED map, and skip a feature that has a default variant."""
                        .formatted(flagKey, renderReports()))
                .isEmpty();
    }

    @And("the same startup did report the incomplete feature {string}")
    public void theSameStartupDidReportTheIncompleteFeature(String flagKey) {
        // The discriminator that makes the silence above meaningful: this startup's
        // completeness pass genuinely RAN and read this classpath. Without it, an
        // implementation that reports nothing ever satisfies the silence exactly as well as
        // a correct one.
        assertThat(reportsNaming(flagKey))
                .as("""
                        WHAT: the same startup that stayed silent about the scenario's own \
                        feature also said nothing about '%s', which IS incomplete on this \
                        classpath. The whole startup said:
                        %s
                        WHY: this is the discriminator between "the completeness pass looked \
                        and found nothing to report" and "the pass never ran at all". Both \
                        leave the silence observation above green, and only one of them is the \
                        promised behaviour.
                        HOW: run the completeness fold over every discovered feature at \
                        catalog build, reporting each incomplete one."""
                        .formatted(flagKey, renderReports()))
                .hasSize(1);
    }

    @And("the contributed variant value {string} of {string} still handles its call")
    public void theContributedVariantStillHandlesItsCall(String value, String flagKey) {
        String expectedClass = variantClassByValueKey.get(flagKey + "/" + value);
        flags.put(flagKey, value);
        Class<?> featureType = compiler().loadIsolated(API_PACKAGE + "." + featureNameFor(flagKey));
        try {
            Object proxy = dispatcher.resolve(featureType);
            callResult = String.valueOf(featureType.getMethod("execute").invoke(proxy));
        } catch (ReflectiveOperationException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            callResult = cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
        assertThat(callResult)
                .as("""
                        WHAT: the contributed variant %s did not handle the call for flag '%s' \
                        value '%s'; the dispatch produced '%s'.
                        WHY: a second discriminator for this scenario's silence -- it proves \
                        the two modules really did complete the feature between them, rather \
                        than the catalog having merged nothing and found nothing to report for \
                        an unrelated reason.
                        HOW: the completeness report is additive; it must leave the merged \
                        variant map and dispatch exactly as they were."""
                        .formatted(expectedClass, flagKey, value, callResult))
                .isEqualTo(expectedClass);
    }

    // --- Oracle-side helpers ---

    private void assertStartupSucceeded() {
        assertThat(startupFailure)
                .as("""
                        WHAT: startup was refused, so no completeness report can be read from \
                        it: %s
                        WHY: this oracle observes a report logged by a startup that COMPLETES. \
                        A refusal here is a different outcome entirely and says nothing about \
                        the report.
                        HOW: if the refusal is an admission refusal, the fixture modules this \
                        scenario assembled are wrong; repair them. Otherwise it is a product \
                        defect in catalog construction."""
                        .formatted(startupFailure == null ? "" : startupFailure.toString()))
                .isNull();
    }

    /** Every record this startup logged before anything dispatched, report or not. */
    private List<LogRecord> allRecordsBeforeFirstDispatch() {
        return List.copyOf(beforeFirstDispatch);
    }

    /**
     * The COMPLETENESS REPORTS among the records this startup logged before anything
     * dispatched. The population is filtered by the one marker the design requires every
     * such report to render -- the literal {@code "implemented: "} behind which the found
     * implementations are listed -- so an unrelated startup warning on the same logger
     * (metadata staleness, for one) can neither inflate the count below nor be judged
     * against this report's required WARNING level.
     */
    private List<LogRecord> reportRecords() {
        return allRecordsBeforeFirstDispatch().stream()
                .filter(record -> renderedMessageOf(record).contains(IMPLEMENTED_MARKER))
                .toList();
    }

    private List<String> reports() {
        return reportRecords().stream().map(CompletenessReportSteps::renderedMessageOf).toList();
    }

    /**
     * The message as the OPERATOR sees it: the record's parameters substituted into its
     * pattern, exactly as a handler renders it. Reading {@code getMessage()} alone would
     * accept a report whose feature name, missing values and implemented values are all
     * parameters the operator never reads, and whose pattern alone says nothing.
     */
    private static String renderedMessageOf(LogRecord record) {
        String message = record.getMessage() == null ? "" : record.getMessage();
        Object[] parameters = record.getParameters();
        if (parameters == null || parameters.length == 0) {
            return message;
        }
        try {
            return java.text.MessageFormat.format(message, parameters);
        } catch (IllegalArgumentException notAPattern) {
            // A message that is not a MessageFormat pattern still reaches the operator as
            // its own text; its parameters are appended so nothing observable is hidden.
            return message + " " + Arrays.toString(parameters);
        }
    }

    private List<String> reportsNaming(String flagKey) {
        return reports().stream().filter(message -> message.contains(flagKey)).toList();
    }

    private String reportFor(String flagKey) {
        List<String> matching = reportsNaming(flagKey);
        assertThat(matching)
                .as("""
                        WHAT: this startup logged no report naming flag '%s'. It logged:
                        %s
                        WHY: the gap this scenario assembled is decidable the moment the \
                        catalog is merged, from the feature's declared values and the merged \
                        variant map alone. Saying nothing means the operator learns of it only \
                        when somebody sets that flag value in production -- which is the \
                        failure this value exists to move earlier.
                        HOW: after merging contributions, compare each feature's declared \
                        values against the merged map and log one WARNING per incomplete \
                        feature through System.Logger("com.flagzen"), before any proxy is \
                        constructed."""
                        .formatted(flagKey, renderReports()))
                .hasSize(1);
        return matching.get(0);
    }

    /**
     * The part of the report that names the gap: everything before the implemented
     * clause. Read separately so "named as missing" cannot be satisfied by a value that
     * appears only in the implemented list.
     */
    private String gapSectionOf(String flagKey) {
        String report = reportFor(flagKey);
        int marker = report.indexOf(IMPLEMENTED_MARKER);
        assertThat(marker)
                .as("""
                        WHAT: the report for flag '%s' does not contain the literal '%s', so \
                        the values it names cannot be read as a gap and an implemented set. It \
                        said:
                        %s
                        WHY: the two halves mean opposite things to the operator; a report \
                        that runs them together cannot be acted on, and this oracle cannot \
                        tell them apart either.
                        HOW: render the found implementations behind the literal '%s'."""
                        .formatted(flagKey, IMPLEMENTED_MARKER, report, IMPLEMENTED_MARKER))
                .isGreaterThanOrEqualTo(0);
        return report.substring(0, marker);
    }

    private List<String> implementedValuesIn(String flagKey) {
        if (!"cross-module-checkout".equals(flagKey)) {
            return List.of();
        }
        return List.copyOf(implementingClassNames().keySet());
    }

    /** Which declared values of CrossModuleCheckout a module on this classpath implements. */
    private Map<String, String> implementingClassNames() {
        Map<String, String> implemented = new LinkedHashMap<>();
        for (String value : declaredByKey.getOrDefault("cross-module-checkout",
                Arrays.stream(CrossModuleCheckout.Variant.values()).map(Enum::name).toList())) {
            String className = "com.flagzen.acceptance.crossmodule.impl."
                    + capitalize(value.toLowerCase()) + "CrossModuleCheckout";
            try {
                implemented.put(value, Class.forName(className).getSimpleName());
            } catch (ClassNotFoundException e) {
                // Not implemented by the impl module: exactly what the gap is made of.
            }
        }
        return implemented;
    }

    private String reportedKeyOf(int declaredCount) {
        return declaredByKey.entrySet().stream()
                .filter(entry -> entry.getValue().size() == declaredCount)
                .map(Map.Entry::getKey)
                .findFirst()
                .orElseThrow(() -> new AssertionError("""
                        WHAT: no feature in this scenario declares %d variant values, so there \
                        is no declared population to conserve.
                        WHY: this step reads the population an earlier Given established.
                        HOW: name the declared count this scenario set up."""
                        .formatted(declaredCount)));
    }

    private List<FeatureMetadata<?>> discoveredMetadata() {
        List<FeatureMetadata<?>> discovered = new ArrayList<>();
        ServiceLoader.load(FeatureMetadata.class).forEach(metadata -> discovered.add(metadata));
        return discovered;
    }

    private List<String> discoveredFlagKeys() {
        return discoveredMetadata().stream().map(FeatureMetadata::flagKey).toList();
    }

    private String renderReports() {
        if (reports().isEmpty()) {
            List<String> everything = allRecordsBeforeFirstDispatch().stream()
                    .map(CompletenessReportSteps::renderedMessageOf).toList();
            return everything.isEmpty()
                    ? "(nothing at all)"
                    : "(no completeness report; the startup logged only: "
                            + String.join(" | ", everything) + ")";
        }
        return String.join("\n---\n", reports());
    }

    private Path compileApiModule(String flagKey, List<String> declared, String defaultValue) {
        String featureName = featureNameFor(flagKey);
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put(API_PACKAGE.replace('.', '/') + "/" + featureName + ".java",
                featureSource(featureName, flagKey, declared));
        if (defaultValue != null) {
            String className = "Default" + featureName;
            variantClassByValueKey.put(flagKey + "/" + defaultValue, className);
            sources.put(API_PACKAGE.replace('.', '/') + "/" + className + ".java",
                    variantSource(API_PACKAGE, featureName, className, defaultValue, true));
        }
        return compiler().compile("api-" + flagKey + (defaultValue == null ? "" : "-defaulted"),
                sources, List.of());
    }

    /** Fixture fact: a feature interface published by a module, with declared values. */
    private String featureSource(String featureName, String flagKey, List<String> declared) {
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
                """.formatted(API_PACKAGE, flagKey, featureName, String.join(",\n        ", declared));
    }

    /** Fixture fact: a variant implementation, optionally the feature's default. */
    private String variantSource(String packageName, String featureName, String className,
                                 String value, boolean isDefault) {
        String featureImport = packageName.equals(API_PACKAGE)
                ? "" : "import %s.%s;\n".formatted(API_PACKAGE, featureName);
        String defaultAnnotation = isDefault
                ? "@com.flagzen.DefaultVariant(of = %s.class)\n".formatted(featureName) : "";
        return """
                package %s;

                import com.flagzen.Variant;
                %s
                @Variant(value = "%s", of = %s.class)
                %spublic class %s implements %s {

                    @Override
                    public String execute() {
                        return "%s";
                    }
                }
                """.formatted(packageName, featureImport, value, featureName, defaultAnnotation,
                        className, featureName, className);
    }

    private String lastDeclaredKey() {
        List<String> keys = List.copyOf(declaredByKey.keySet());
        return keys.get(keys.size() - 1);
    }

    /** "complete-checkout" to "CompleteCheckout": the fixture feature name for a flag key. */
    private static String featureNameFor(String flagKey) {
        StringBuilder name = new StringBuilder();
        for (String part : flagKey.split("-")) {
            name.append(capitalize(part));
        }
        return name.toString();
    }

    private static String capitalize(String word) {
        return word.isEmpty() ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1);
    }

    private static List<String> splitValues(String values) {
        return Arrays.stream(values.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
    }
}
