package com.flagzen.acceptance.steps;

import com.flagzen.FeatureDispatcher;
import com.flagzen.FlagZen;
import com.flagzen.FlagZenException;
import com.flagzen.processor.FlagZenProcessor;
import com.flagzen.spi.FlagProvider;
import com.google.testing.compile.Compilation;
import com.google.testing.compile.Compiler;
import com.google.testing.compile.JavaFileObjects;
import io.cucumber.java.After;
import io.cucumber.java.en.And;
import io.cucumber.java.en.Given;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;

import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import javax.tools.StandardLocation;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Step definitions for the cross-module declaration of a REQUIRED feature: the feature's
 * own module compiles once it declares that its variants arrive from other modules, and
 * startup -- not javac -- then decides whether that promise of totality was kept.
 *
 * <p>Two driving ports, one per half of the behaviour, and nothing else:
 * <ul>
 *   <li>the Java compiler running the published annotation processor, for the declaration
 *       and the diagnostic it changes;</li>
 *   <li>{@link FlagZen#dispatcher(java.util.function.Consumer)} with a step-local
 *       {@link FlagProvider}, for the startup refusal.</li>
 * </ul>
 * No {@code com.flagzen.internal} type is named: an author meets this behaviour as a
 * compiler message and an operator meets it as a refused startup, or not at all.
 *
 * <p>The runtime half compiles its fixture modules with real javac and exposes them
 * through a thread-context class loader ({@link IsolatedModuleCompiler}), because the
 * refusal under test is GLOBAL to a catalog build: a permanently installed incomplete
 * REQUIRED cross-module feature would refuse startup for every other scenario in this
 * suite.
 */
public class CrossModuleDeclarationSteps {

    /** How a feature's author declares, on the interface, that variants arrive elsewhere. */
    private static final String DECLARATION_KEY = "flagzen:cross-module-variants";

    /** How a build declares the same thing once, for a compilation that is cross-module throughout. */
    private static final String DECLARATION_OPTION = "-Aflagzen.crossModuleVariants=on";

    /** The literal the completeness vocabulary renders the found implementations behind. */
    private static final String IMPLEMENTED_MARKER = "implemented: ";

    /** The ADR-029 warning key for a declared value with no implementation in this compilation. */
    private static final String UNUSED_VARIANT_KEY = "flagzen:unused-variant";

    /** javac's own complaint about an option no processor claims. */
    private static final String UNRECOGNISED_OPTION_PHRASE = "not recognized by any processor";

    private static final String COMPILE_PACKAGE = "com.flagzen.acceptance.crossmodule.declared.compile";
    private static final String API_PACKAGE = "com.flagzen.acceptance.crossmodule.declared.api";
    private static final String IMPL_PACKAGE_ROOT = "com.flagzen.acceptance.crossmodule.declared.impl";

    // --- compile-time half ---

    private String featureName;
    private String compileFlagKey;
    private List<String> compileDeclaredValues = List.of();
    private boolean declaredOnInterface;
    private boolean declaredByBuild;
    private Compilation compilation;

    // --- runtime half ---

    private IsolatedModuleCompiler compiler;
    private final List<Path> apiClasspath = new ArrayList<>();
    private final List<Path> contributorClasspath = new ArrayList<>();
    private final Map<String, List<String>> declaredByKey = new LinkedHashMap<>();
    private final Map<String, String> variantClassByValueKey = new LinkedHashMap<>();
    private final Map<String, String> flags = new LinkedHashMap<>();
    private final List<String> expectedMissing = new ArrayList<>();

    private FeatureDispatcher dispatcher;
    private RuntimeException startupFailure;

    @After("@US-XM-09")
    public void releaseScenarioResources() {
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

    // --- Given: a REQUIRED feature whose implementations are not in its compilation ---

    @Given("a REQUIRED feature {string} with flag key {string} declaring the variant values {string}")
    public void aRequiredFeatureDeclaringTheVariantValues(String name, String flagKey, String values) {
        this.featureName = name;
        this.compileFlagKey = flagKey;
        this.compileDeclaredValues = splitValues(values);
        assertThat(compileDeclaredValues)
                .as("""
                        WHAT: this scenario names no declared variant value for feature %s.
                        WHY: the behaviour under test is about the declared values a \
                        compilation cannot see an implementation for; with none declared \
                        there is nothing for the compiler to defer.
                        HOW: name at least one variant value in the Given."""
                        .formatted(name))
                .isNotEmpty();
    }

    @And("no module in that compilation implements any of those values")
    public void noModuleInThatCompilationImplementsAnyOfThoseValues() {
        // Fixture fact, stated rather than assumed: the compilation below contains the
        // feature interface and nothing else. It is the whole stimulus -- a REQUIRED
        // feature whose implementations live in modules this compilation cannot see.
        assertThat(declaredOnInterface || declaredByBuild)
                .as("""
                        WHAT: a declaration channel was already chosen before this step \
                        established that the compilation implements nothing.
                        WHY: the steps would then read in an order where the stimulus is \
                        assembled after it is declared, and a later reader could not tell \
                        which fact the scenario is actually varying.
                        HOW: keep this step before the step that declares the feature \
                        cross-module.""")
                .isFalse();
    }

    @And("the author declares the feature cross-module on the interface itself")
    public void theAuthorDeclaresTheFeatureCrossModule() {
        declaredOnInterface = true;
    }

    @And("the build declares the whole compilation cross-module")
    public void theBuildDeclaresTheWholeCompilationCrossModule() {
        declaredByBuild = true;
    }

    // --- When: one compilation ---

    @When("that module is compiled")
    public void thatModuleIsCompiled() {
        compilation = compileFeatureModule(declaredOnInterface, declaredByBuild);
    }

    // --- Then: the compiler admits the module, keeps generating, and warns ---

    @Then("the module compiles")
    public void theModuleCompiles() {
        assertThat(compilation.status())
                .as("""
                        WHAT: the module that publishes REQUIRED feature '%s' was refused by \
                        the compiler even though it declares that its variants arrive from \
                        other modules. javac said:
                        %s
                        WHY: a REQUIRED feature promises that every declared value has an \
                        implementation. While the implementations are compiled elsewhere, \
                        the feature's own compilation can no longer see them, so holding the \
                        author to a proof they cannot produce makes the whole cross-module \
                        arrangement uncompilable -- the declared values are not missing, \
                        they are simply not here.
                        HOW: read the declaration (either '%s' on the @Feature interface or \
                        the project-wide '%s') and, for a feature that carries it, downgrade \
                        the REQUIRED coverage ERROR to a warning instead of refusing the \
                        compilation.
                        """
                        .formatted(compileFlagKey, renderDiagnostics(), DECLARATION_KEY,
                                DECLARATION_OPTION))
                .isEqualTo(Compilation.Status.SUCCESS);
    }

    @And("it generated the feature's metadata and registered it for startup discovery")
    public void itGeneratedTheFeaturesMetadataAndRegisteredIt() {
        String metadataClass = COMPILE_PACKAGE + "." + featureName + "_FlagZenMetadata";
        assertThat(compilation.generatedSourceFile(metadataClass))
                .as("""
                        WHAT: the compilation produced no %s. It generated: %s
                        WHY: this is the discriminator between a downgrade that WARNS AND \
                        CONTINUES and one that warns and then stops. Stopping leaves the \
                        module with no metadata and no service registration at all, so the \
                        feature is invisible to startup discovery -- the completeness check \
                        this value defers to startup could never run, and the author would \
                        have traded a loud compile error for a feature that silently does \
                        not exist.
                        HOW: emit the warning and fall through into code generation, exactly \
                        as a complete feature does.
                        """
                        .formatted(metadataClass, generatedFileNames()))
                .isPresent();
        assertThat(compilation.generatedFile(StandardLocation.CLASS_OUTPUT, "",
                        "META-INF/services/com.flagzen.spi.FeatureMetadata"))
                .as("""
                        WHAT: the compilation registered no FeatureMetadata service entry. \
                        It generated: %s
                        WHY: generated metadata that no service file names is never \
                        discovered at startup, so the feature would be as absent at runtime \
                        as if nothing had been generated.
                        HOW: register the generated metadata in \
                        META-INF/services/com.flagzen.spi.FeatureMetadata, as for any other \
                        feature.
                        """
                        .formatted(generatedFileNames()))
                .isPresent();
    }

    @And("the compiler warns that {string} still owes {string} and defers the check to startup")
    public void theCompilerWarnsAboutTheDeferral(String flagKey, String values) {
        List<String> owed = splitValues(values);
        List<String> warnings = messagesOf(compilation.warnings());
        List<String> deferrals = warnings.stream()
                .filter(message -> message.contains(flagKey) && message.contains("REQUIRED"))
                .toList();
        assertThat(deferrals)
                .as("""
                        WHAT: the compilation of REQUIRED feature '%s' produced no warning \
                        naming that flag key and its REQUIRED fallback. javac said:
                        %s
                        WHY: silence here is the one outcome worse than either the error or \
                        the warning. REQUIRED is a promise of totality, and the author has \
                        just been allowed to compile without proving it; they must learn \
                        that the promise now rests on a startup check, not on javac. A \
                        suppression key that quietly removed the guarantee would let them \
                        suppress noise and lose something they never agreed to give up.
                        HOW: for a feature that declares itself cross-module, print one \
                        WARNING naming the flag key, its REQUIRED fallback, the declared \
                        values with no implementation here, and the deferral of the check to \
                        startup.
                        """
                        .formatted(flagKey, renderDiagnostics()))
                .hasSize(1);
        String deferral = deferrals.get(0);
        assertThat(deferral)
                .as("""
                        WHAT: the deferral warning for '%s' does not name every declared \
                        value left unimplemented (%s). It said:
                        %s
                        WHY: these are exactly the values whose implementations the author \
                        now has to place in some other module. A warning that says the \
                        feature is incomplete without saying which values are missing tells \
                        them a gap exists without telling them what to write.
                        HOW: name each declared value with no implementation in this \
                        compilation.
                        """
                        .formatted(flagKey, owed, deferral))
                .contains(owed);
        assertThat(deferral)
                .as("""
                        WHAT: the deferral warning for '%s' does not say that the coverage \
                        check moved to startup. It said:
                        %s
                        WHY: WHAT and WHY without HOW leaves the author reading a warning \
                        about a REQUIRED feature that compiled anyway, with no way to tell \
                        whether the guarantee still exists. It does -- it is now checked \
                        when the application starts -- and that is the single fact this \
                        warning exists to carry.
                        HOW: state the deferral in a phrase the author can act on, such as \
                        'checked at startup' or 'when the application starts'; a bare word \
                        such as 'startup' alone is not asserted here, but neither is silence \
                        accepted.
                        """
                        .formatted(flagKey, deferral))
                .containsPattern("(?i)at startup|when the application starts");
        assertThat(messagesOf(compilation.errors()))
                .as("""
                        WHAT: the compilation also reported errors: %s
                        WHY: the downgrade replaces the REQUIRED coverage error; an error \
                        alongside the warning means the author still cannot build, and the \
                        warning is then decoration on a refusal.
                        HOW: report the deferral as a WARNING only.
                        """
                        .formatted(messagesOf(compilation.errors())))
                .isEmpty();
    }

    @And("the compiler does not warn that any of those values is an unused variant")
    public void theCompilerDoesNotWarnAboutUnusedVariants() {
        assertThat(messagesOf(compilation.warnings()))
                .as("""
                        WHAT: the compilation of declared cross-module feature '%s' still \
                        reported the '%s' warning for a declared value with no implementation \
                        here. javac said:
                        %s
                        WHY: that warning tells the author a declared value is implemented by \
                        nobody and is probably dead. For a feature that has just declared that \
                        its implementations arrive from other modules, it reports the normal \
                        arrangement as a mistake -- once per declared value, in the one \
                        compilation that can never see them. Noise of that kind is what makes \
                        an author suppress warnings wholesale and lose the deferral warning \
                        along with it.
                        HOW: for a feature carrying the cross-module declaration, suppress the \
                        '%s' warning; keep its ADR-029 severity and wording unchanged for \
                        every other feature.
                        """
                        .formatted(compileFlagKey, UNUSED_VARIANT_KEY, renderDiagnostics(),
                                UNUSED_VARIANT_KEY))
                .noneMatch(message -> message.contains(UNUSED_VARIANT_KEY));
    }

    @And("a second REQUIRED feature {string} compiled alongside it, declaring nothing, is still refused naming {string}")
    public void aSecondUndeclaredFeatureInTheSameCompilationIsStillRefused(String secondFeature,
                                                                          String values) {
        // The falsifier for a PER-COMPILATION reading of the declaration: both features are
        // compiled in ONE javac run, one carrying the key and one carrying nothing. A
        // downgrade keyed on the compilation (or on the mere presence of the key anywhere in
        // the round) would let this compilation succeed and would redden here.
        String secondKey = secondFeature.toLowerCase(Locale.ROOT) + "-undeclared";
        Compilation mixed = compileFeatureModuleWith(
                undeclaredFeatureSource(secondFeature, secondKey, compileDeclaredValues));
        List<String> errors = messagesOf(mixed.errors());
        assertThat(mixed.status())
                .as("""
                        WHAT: a compilation containing BOTH declared cross-module feature '%s' \
                        and a second REQUIRED feature '%s' that declares nothing succeeded. \
                        javac said:
                        %s
                        WHY: the declaration is made per FEATURE, on the interface that owns \
                        the promise. A reading that applies it to the whole compilation lets \
                        one author's declaration silently remove another feature's \
                        compile-time totality -- the sibling in the same module never said its \
                        variants live elsewhere, and its REQUIRED promise is still provable \
                        right here.
                        HOW: read '%s' off the @Feature interface being validated, never off \
                        the compilation or the round.
                        """
                        .formatted(compileFlagKey, secondKey, renderDiagnostics(mixed),
                                DECLARATION_KEY))
                .isEqualTo(Compilation.Status.FAILURE);
        for (String value : splitValues(values)) {
            assertThat(errors)
                    .as("""
                            WHAT: the refusal of undeclared feature '%s' does not name its \
                            uncovered value '%s'. javac said:
                            %s
                            WHY: the sibling's error must be exactly today's REQUIRED coverage \
                            error, value by value; a refusal that lost that detail is an \
                            unagreed change riding along with this one.
                            HOW: leave the undeclared feature's coverage error untouched when \
                            another feature in the same compilation carries the declaration.
                            """
                            .formatted(secondKey, value, renderDiagnostics(mixed)))
                    .anyMatch(message -> message.contains(value));
        }
        assertThat(errors)
                .as("""
                        WHAT: this compilation also reported an ERROR naming the DECLARED \
                        feature '%s'. javac said:
                        %s
                        WHY: the declared feature's own coverage error is the thing this value \
                        removes. Sharing a compilation with an undeclared sibling must not \
                        bring it back, or a cross-module module becomes uncompilable again as \
                        soon as any neighbour is incomplete.
                        HOW: decide the severity per feature, from that feature's own \
                        declaration.
                        """
                        .formatted(compileFlagKey, renderDiagnostics(mixed)))
                .noneMatch(message -> message.contains(compileFlagKey));
    }

    @And("the identical source without that declaration is still refused at compile time, naming {string}")
    public void theIdenticalSourceWithoutTheDeclarationIsStillRefused(String values) {
        // The falsifier for an UNCONDITIONAL downgrade: without the declaration, the same
        // source must still be refused. Compiled here, from the same template, so the only
        // difference between this compilation and the one above is the declaration itself.
        Compilation undeclared = compileFeatureModule(false, false);
        assertThat(undeclared.status())
                .as("""
                        WHAT: a REQUIRED feature that declares NOTHING about cross-module \
                        variants compiled even though this compilation implements none of \
                        its declared values. javac said:
                        %s
                        WHY: this is the discriminator between a declaration that is read and \
                        a downgrade that fires for everyone. An author who never said their \
                        variants live elsewhere still gets compile-time totality from \
                        REQUIRED -- it is the strongest guarantee this library offers, and \
                        losing it silently is exactly what the dedicated declaration key \
                        exists to prevent.
                        HOW: downgrade the error only for a feature that carries the \
                        declaration, through '%s' or the project-wide '%s'.
                        """
                        .formatted(renderDiagnostics(undeclared), DECLARATION_KEY, DECLARATION_OPTION))
                .isEqualTo(Compilation.Status.FAILURE);
        for (String value : splitValues(values)) {
            assertThat(messagesOf(undeclared.errors()))
                    .as("""
                            WHAT: the refusal of the undeclared feature does not name the \
                            uncovered value '%s'. javac said:
                            %s
                            WHY: today's error names each uncovered declared value, and this \
                            value changes only the DECLARED case. An undeclared feature whose \
                            refusal lost that detail is an unagreed behaviour change riding \
                            along with this one.
                            HOW: leave the undeclared REQUIRED coverage error exactly as it \
                            is.
                            """
                            .formatted(value, renderDiagnostics(undeclared)))
                    .anyMatch(message -> message.contains(value));
        }
    }

    @And("the compiler does not report that declaration as something no processor understood")
    public void theCompilerDoesNotReportTheOptionAsUnrecognised() {
        assertThat(messagesOf(compilation.diagnostics()))
                .as("""
                        WHAT: javac reported the build-wide declaration '%s' as an option no \
                        processor recognises. It said:
                        %s
                        WHY: an option nothing claims is an option nothing reads. The warning \
                        is javac telling the build that this declaration had no effect, and \
                        a build that is cross-module throughout would be configuring \
                        something nobody listens to.
                        HOW: declare the option name on the processor's supported options, so \
                        the processor is its reader.
                        """
                        .formatted(DECLARATION_OPTION, renderDiagnostics()))
                .noneMatch(message -> message.contains(UNRECOGNISED_OPTION_PHRASE));
    }

    // --- Given: published modules, for the startup half ---

    @Given("a published module declares the REQUIRED feature {string} cross-module, with the variant values {string} in that order")
    public void aPublishedModuleDeclaresTheRequiredFeature(String flagKey, String values) {
        publishFeatureModule(flagKey, splitValues(values), "REQUIRED", null);
    }

    @And("a published module declares the non-REQUIRED feature {string} cross-module, with the variant values {string} in that order")
    public void aPublishedModuleDeclaresTheNonRequiredFeature(String flagKey, String values) {
        publishFeatureModule(flagKey, splitValues(values), "NOOP", null);
    }

    @And("that module ships {string} as the feature's own default variant, leaving {string} to no module")
    public void thatModuleShipsItsOwnDefaultVariant(String defaultValue, String uncoveredValue) {
        String flagKey = lastPublishedKey();
        List<String> declared = declaredByKey.get(flagKey);
        assertThat(declared)
                .as("""
                        WHAT: '%s' is not among the declared values of '%s' (%s), so this \
                        Given leaves nothing unimplemented.
                        WHY: the admission this scenario observes is only meaningful while a \
                        declared value genuinely has no @Variant anywhere; without one, \
                        startup would have nothing to decide about.
                        HOW: name a declared value no module implements."""
                        .formatted(uncoveredValue, flagKey, declared))
                .contains(uncoveredValue);
        // The default must live in the feature's OWN module: it is baked into that module's
        // generated metadata. Recompiled rather than appended, so the module on the
        // classpath is the one that ships the default.
        apiClasspath.clear();
        publishFeatureModule(flagKey, declared, "REQUIRED", defaultValue);
    }

    @And("the module {string} contributes the variant value {string} of {string}")
    public void theModuleContributesTheVariantValue(String module, String value, String flagKey) {
        List<String> declared = declaredByKey.get(flagKey);
        assertThat(declared)
                .as("""
                        WHAT: '%s' is not among the values '%s' declares (%s).
                        WHY: a contributed value outside the declared set is refused at \
                        startup by the admission rule, so this scenario would observe that \
                        refusal instead of the completeness rule it is about.
                        HOW: contribute a value the feature declares."""
                        .formatted(value, flagKey, declared))
                .contains(value);
        String feature = featureNameFor(flagKey);
        String packageName = IMPL_PACKAGE_ROOT + "." + module;
        String className = capitalize(module) + feature;
        variantClassByValueKey.put(flagKey + "/" + value, className);
        Path classes = compiler().compile("impl-" + flagKey + "-" + module,
                Map.of(packageName.replace('.', '/') + "/" + className + ".java",
                        variantSource(packageName, feature, className, value, false)),
                List.copyOf(apiClasspath));
        contributorClasspath.add(classes);
    }

    // --- When: one startup over those modules ---

    @When("the application starts over those published modules")
    public void theApplicationStartsOverThosePublishedModules() {
        List<Path> classpath = new ArrayList<>(apiClasspath);
        classpath.addAll(contributorClasspath);
        // Additive, never substitutive: the suite's own fixtures stay visible, so this
        // startup is judged on a realistic classpath rather than on the scenario's modules
        // alone.
        compiler().installAsContextClassLoader(List.copyOf(classpath));
        FlagProvider provider = key -> Optional.ofNullable(flags.get(key));
        try {
            dispatcher = FlagZen.dispatcher(config -> config.provider(provider));
        } catch (RuntimeException e) {
            startupFailure = e;
        }
    }

    // --- Then: the startup refusal ---

    @Then("startup is refused before any feature proxy is handed out")
    public void startupIsRefusedBeforeAnyProxyIsHandedOut() {
        assertThat(startupFailure)
                .as("""
                        WHAT: startup completed for a REQUIRED feature that declared itself \
                        cross-module and whose declared value no module on the assembled \
                        classpath implements.
                        WHY: REQUIRED is a promise that every declared value can be served. \
                        Compiling that feature was allowed only because the proof moved to \
                        startup -- so if startup does not make it, the promise has been \
                        dropped entirely, and the operator meets it instead as a dispatch \
                        that fails for whoever first sets that flag value in production.
                        HOW: after merging contributions, raise FlagZenException from the \
                        catalog build when a feature's fallback is REQUIRED, it declared \
                        itself cross-module, no default variant survives the merge, and a \
                        declared value has no implementation.
                        """)
                .isNotNull()
                .isInstanceOf(FlagZenException.class);
        assertThat(dispatcher)
                .as("""
                        WHAT: startup both refused and handed back a dispatcher.
                        WHY: the refusal is meant to arrive before anything can be resolved. \
                        A dispatcher that exists after a refusal would let the application \
                        serve traffic from a catalog that was judged unusable.
                        HOW: let the FlagZenException propagate out of the dispatcher \
                        construction, before any proxy is built.
                        """)
                .isNull();
    }

    @And("the refusal names the flag key {string} and its feature interface")
    public void theRefusalNamesTheFlagKeyAndItsFeatureInterface(String flagKey) {
        String qualifiedFeature = API_PACKAGE + "." + featureNameFor(flagKey);
        assertThat(refusal())
                .as("""
                        WHAT: the refusal does not name both flag key '%s' and its feature \
                        interface %s. It said:
                        %s
                        WHY: the operator fixes this by editing a type, not a flag key; a \
                        refusal that names only the key leaves them searching a classpath of \
                        many modules for which interface declares it. A refusal that names \
                        neither is a stopped application with no address.
                        HOW: name the flag key and the feature's fully qualified interface \
                        name in the message.
                        """
                        .formatted(flagKey, qualifiedFeature, refusal()))
                .contains(flagKey)
                .contains(qualifiedFeature);
    }

    @And("the refusal names {string} as the declared values no module implements")
    public void theRefusalNamesTheMissingValues(String values) {
        List<String> missing = splitValues(values);
        expectedMissing.clear();
        expectedMissing.addAll(missing);
        String gapSection = gapSection();
        assertThat(gapSection)
                .as("""
                        WHAT: the refusal does not name every declared value left \
                        unimplemented (%s). Before '%s' it said:
                        %s
                        WHY: these are exactly the values that make the REQUIRED promise \
                        unkeepable, and the whole list is the work the operator has to close. \
                        A refusal naming one of two leaves them fixing half the problem and \
                        meeting the same stopped startup again.
                        HOW: name each declared value absent from the merged variant map.
                        """
                        .formatted(missing, IMPLEMENTED_MARKER, gapSection))
                .contains(missing);
    }

    @And("the refusal lists those values in the feature's declaration order")
    public void theRefusalListsThoseValuesInDeclarationOrder() {
        assertThat(expectedMissing)
                .as("""
                        WHAT: no expected missing values were established, so there is no \
                        sequence whose order can be read.
                        WHY: this step reads the list the preceding Then named.
                        HOW: precede this step with the step naming the unimplemented \
                        values.""")
                .hasSizeGreaterThan(1);
        String gapSection = gapSection();
        for (int index = 1; index < expectedMissing.size(); index++) {
            assertThat(gapSection.indexOf(expectedMissing.get(index)))
                    .as("""
                            WHAT: the refusal lists the unimplemented values out of the \
                            feature's declaration order: '%s' is expected to follow '%s'. \
                            Expected sequence %s. Before '%s' it said:
                            %s
                            WHY: declaration order is the order the operator reads in the \
                            feature's own Variant enum, and the only order that is a function \
                            of the source rather than of a map's iteration or of classpath \
                            order. This feature declares its values in an order alphabetical \
                            sorting does NOT reproduce, so a sorted or hash-ordered render \
                            fails here and the claim is genuinely falsifiable.
                            HOW: carry the declared values as the ordered list the metadata \
                            reports and filter it, preserving that order.
                            """
                            .formatted(expectedMissing.get(index), expectedMissing.get(index - 1),
                                    expectedMissing, IMPLEMENTED_MARKER, gapSection))
                    .isGreaterThan(gapSection.indexOf(expectedMissing.get(index - 1)));
        }
    }

    @And("the refusal reports {string} as what the assembled catalog did find")
    public void theRefusalReportsWhatTheCatalogFound(String implementedClause) {
        assertThat(refusal())
                .as("""
                        WHAT: the refusal does not state '%s'. It said:
                        %s
                        WHY: this is the discriminator between a refusal computed from the \
                        ASSEMBLED catalog and one computed from the feature's own metadata. \
                        A cross-module feature's own generated variant map is empty -- every \
                        implementation arrives from another module -- so a refusal that read \
                        the raw metadata would name every declared value missing and find \
                        nothing implemented. It would refuse exactly the arrangement this \
                        whole feature exists to support.
                        HOW: judge completeness after the contributions are merged, and \
                        render the merged map's declared keys behind '%s'.
                        """
                        .formatted(implementedClause, refusal(), IMPLEMENTED_MARKER))
                .contains(implementedClause);
    }

    @And("the reported missing and implemented values together account for all {int} values {string} declares")
    public void theReportedValuesAccountForEveryDeclaredValue(int declaredCount, String flagKey) {
        List<String> declared = declaredByKey.get(flagKey);
        assertThat(declared)
                .as("""
                        WHAT: feature '%s' declares %s, not the %d values this step counts \
                        against.
                        WHY: the declared values are the population the refusal partitions; \
                        a different population makes the conservation law below mean \
                        something else.
                        HOW: name the declared count this scenario set up."""
                        .formatted(flagKey, declared, declaredCount))
                .hasSize(declaredCount);
        String message = refusal();
        String gapSection = gapSection();
        String implementedSection = message.substring(message.indexOf(IMPLEMENTED_MARKER));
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
        // PARTITION over the declared population: the two halves must sum back to it and
        // must not overlap. A refusal that silently drops a declared value from both halves
        // is the exact defect this conservation law catches.
        assertThat(named)
                .as("""
                        WHAT: the refusal accounts for %s, not for all %d values '%s' \
                        declares (%s). It said:
                        %s
                        WHY: the declared values are the whole the refusal partitions into \
                        "missing" and "implemented". A value in neither half has vanished \
                        from the operator's view at the very moment the application stopped \
                        for it.
                        HOW: partition the full declared list, so every declared value lands \
                        in exactly one half of the message.
                        """
                        .formatted(named, declaredCount, flagKey, declared, message))
                .containsExactlyInAnyOrderElementsOf(declared);
        assertThat(inBoth)
                .as("""
                        WHAT: the refusal names %s as BOTH unimplemented and implemented. It \
                        said:
                        %s
                        WHY: the two halves are meant to be disjoint; a value in both tells \
                        the operator opposite things about the same value in one sentence.
                        HOW: derive the missing half as the declared values minus the merged \
                        map's keys, and the implemented half as their complement.
                        """
                        .formatted(inBoth, message))
                .isEmpty();
    }

    @And("the refusal tells the operator how to close the gap")
    public void theRefusalTellsTheOperatorHowToCloseTheGap() {
        assertThat(refusal())
                .as("""
                        WHAT: the refusal does not tell the operator what to do about the \
                        gap. It said:
                        %s
                        WHY: this refusal stops the application. A message that states only \
                        what is missing leaves the operator to infer the remedy, and here \
                        there are three legitimate ones -- only they know which was intended.
                        HOW: state all three remedies in phrases the operator can act on, \
                        not bare verbs -- '@Variant in any module', '@DefaultVariant' and \
                        'remove the value from the Variant enum' -- the same wording the \
                        startup completeness warning already uses for the same rule. Single \
                        common words such as 'add' or 'remove' match incidental prose and \
                        would pass on a message that states no remedy at all.
                        """
                        .formatted(refusal()))
                .containsIgnoringCase("@Variant in any module")
                .containsIgnoringCase("@DefaultVariant")
                .containsIgnoringCase("remove the value from the Variant enum");
    }

    @And("the refusal says nothing about {string}, whose identical gap promises no totality")
    public void theRefusalSaysNothingAboutTheNonRequiredFeature(String flagKey) {
        assertThat(refusal())
                .as("""
                        WHAT: the refusal also names '%s', a feature with the identical gap \
                        whose fallback is not REQUIRED. It said:
                        %s
                        WHY: this is the discriminator between a refusal that keys on the \
                        REQUIRED promise and one that keys on the cross-module declaration \
                        alone. A non-REQUIRED feature promised no totality: its unimplemented \
                        declared value is reported as a warning and the application starts. \
                        Refusing it would stop every application that has a declared value \
                        still awaiting implementation.
                        HOW: refuse only when the feature's fallback is REQUIRED; otherwise \
                        log the completeness warning and continue.
                        """
                        .formatted(flagKey, refusal()))
                .doesNotContain(flagKey);
    }

    // --- Then: the startups this rule must still admit ---

    @Then("startup completes and hands the application a working dispatcher")
    public void startupCompletesAndHandsAWorkingDispatcher() {
        assertThat(startupFailure)
                .as("""
                        WHAT: startup was refused: %s
                        WHY: this REQUIRED cross-module feature CAN serve every value it \
                        declares on this classpath, so there is no unkept promise to refuse \
                        for. A refusal here would make the declaration unusable: it would \
                        stop exactly the arrangement it exists to permit.
                        HOW: judge completeness against the MERGED catalog, and treat a \
                        surviving default variant as the answer for every value no @Variant \
                        claims -- the same rule the compile-time coverage check already \
                        follows.
                        """
                        .formatted(startupFailure == null ? "" : startupFailure.getMessage()))
                .isNull();
        assertThat(dispatcher)
                .as("""
                        WHAT: startup produced no dispatcher.
                        WHY: the application cannot resolve a single feature without one.
                        HOW: return the constructed dispatcher once the catalog is judged \
                        complete.
                        """)
                .isNotNull();
    }

    @And("the contributed variant value {string} of {string} handles its call")
    public void theContributedVariantHandlesItsCall(String value, String flagKey) {
        String expectedClass = variantClassByValueKey.get(flagKey + "/" + value);
        assertThat(dispatchResultFor(flagKey, value))
                .as("""
                        WHAT: the variant %s contributed from another module did not handle \
                        the call for flag '%s' value '%s'.
                        WHY: the discriminator for this scenario's admission -- it proves the \
                        two modules really did complete the feature between them, rather than \
                        startup having admitted a catalog in which nothing was merged and so \
                        nothing looked missing.
                        HOW: the REQUIRED completeness check is a judgement on the merged \
                        catalog; it must leave the merged variant map and dispatch exactly as \
                        they were.
                        """
                        .formatted(expectedClass, flagKey, value))
                .isEqualTo(expectedClass);
    }

    @And("the unimplemented value {string} of {string} is served by the feature's own default")
    public void theUnimplementedValueIsServedByTheDefault(String value, String flagKey) {
        String expectedClass = "Default" + featureNameFor(flagKey);
        assertThat(dispatchResultFor(flagKey, value))
                .as("""
                        WHAT: flag '%s' set to the unimplemented declared value '%s' was not \
                        served by the feature's own default variant %s.
                        WHY: the discriminator for this scenario's admission -- it proves the \
                        default genuinely answers for the value no module implements, which is \
                        the whole reason startup has nothing to refuse here. Without it, a \
                        startup that admitted the catalog by skipping the check entirely would \
                        look identical.
                        HOW: the completeness judgement is additive; it must leave the default \
                        slot and dispatch exactly as they were.
                        """
                        .formatted(flagKey, value, expectedClass))
                .isEqualTo(expectedClass);
    }

    // --- Oracle-side helpers ---

    private String dispatchResultFor(String flagKey, String value) {
        flags.put(flagKey, value);
        Class<?> featureType = compiler().loadIsolated(API_PACKAGE + "." + featureNameFor(flagKey));
        try {
            Object proxy = dispatcher.resolve(featureType);
            return String.valueOf(featureType.getMethod("execute").invoke(proxy));
        } catch (ReflectiveOperationException e) {
            Throwable cause = e.getCause() == null ? e : e.getCause();
            return cause.getClass().getSimpleName() + ": " + cause.getMessage();
        }
    }

    private String refusal() {
        assertThat(startupFailure)
                .as("""
                        WHAT: this startup was not refused, so there is no refusal message to \
                        read.
                        WHY: every observation below describes the message a refused startup \
                        gives the operator; with no refusal they would all pass or fail for \
                        the wrong reason.
                        HOW: precede these steps with the step that observes the refusal.""")
                .isNotNull();
        return String.valueOf(startupFailure.getMessage());
    }

    /**
     * The part of the refusal that names the gap: everything before the implemented
     * clause. Read separately so "named as missing" cannot be satisfied by a value that
     * appears only in the implemented list.
     */
    private String gapSection() {
        String message = refusal();
        int marker = message.indexOf(IMPLEMENTED_MARKER);
        assertThat(marker)
                .as("""
                        WHAT: the refusal does not contain the literal '%s', so the values it \
                        names cannot be read as a gap and an implemented set. It said:
                        %s
                        WHY: the two halves mean opposite things to the operator; a message \
                        that runs them together cannot be acted on, and this oracle cannot \
                        tell them apart either.
                        HOW: render the found implementations behind the literal '%s', as the \
                        startup completeness warning already does for the same rule.
                        """
                        .formatted(IMPLEMENTED_MARKER, message, IMPLEMENTED_MARKER))
                .isGreaterThanOrEqualTo(0);
        return message.substring(0, marker);
    }

    private Compilation compileFeatureModule(boolean onInterface, boolean byBuild) {
        JavaFileObject source = JavaFileObjects.forSourceString(
                COMPILE_PACKAGE + "." + featureName,
                compileFeatureSource(onInterface));
        Compiler javac = Compiler.javac().withProcessors(new FlagZenProcessor());
        if (byBuild) {
            javac = javac.withOptions(DECLARATION_OPTION);
        }
        return javac.compile(source);
    }

    /** The declared feature plus one sibling, in a single compilation. */
    private Compilation compileFeatureModuleWith(Map<String, String> sibling) {
        List<JavaFileObject> sources = new ArrayList<>();
        sources.add(JavaFileObjects.forSourceString(
                COMPILE_PACKAGE + "." + featureName, compileFeatureSource(true)));
        sibling.forEach((qualifiedName, text) ->
                sources.add(JavaFileObjects.forSourceString(qualifiedName, text)));
        return Compiler.javac().withProcessors(new FlagZenProcessor()).compile(sources);
    }

    /** Fixture fact: a REQUIRED feature interface carrying NO cross-module declaration. */
    private Map<String, String> undeclaredFeatureSource(String feature, String flagKey,
                                                        List<String> declared) {
        return Map.of(COMPILE_PACKAGE + "." + feature, """
                package %s;

                import com.flagzen.FallbackStrategy;
                import com.flagzen.Feature;

                @Feature(value = "%s", fallback = FallbackStrategy.REQUIRED)
                public interface %s {

                    String execute();

                    enum Variant {
                        %s
                    }
                }
                """.formatted(COMPILE_PACKAGE, flagKey, feature,
                        String.join(",\n        ", declared)));
    }

    /** Fixture fact: a REQUIRED feature interface, and not one variant of it. */
    private String compileFeatureSource(boolean onInterface) {
        return """
                package %s;

                import com.flagzen.FallbackStrategy;
                import com.flagzen.Feature;

                @Feature(value = "%s", fallback = FallbackStrategy.REQUIRED)
                %spublic interface %s {

                    String execute();

                    enum Variant {
                        %s
                    }
                }
                """.formatted(COMPILE_PACKAGE, compileFlagKey,
                        onInterface ? "@SuppressWarnings(\"%s\")%n".formatted(DECLARATION_KEY) : "",
                        featureName, String.join(",\n        ", compileDeclaredValues));
    }

    private void publishFeatureModule(String flagKey, List<String> declared, String fallback,
                                      String defaultValue) {
        declaredByKey.put(flagKey, declared);
        String feature = featureNameFor(flagKey);
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put(API_PACKAGE.replace('.', '/') + "/" + feature + ".java",
                publishedFeatureSource(feature, flagKey, declared, fallback));
        if (defaultValue != null) {
            String className = "Default" + feature;
            variantClassByValueKey.put(flagKey + "/" + defaultValue, className);
            sources.put(API_PACKAGE.replace('.', '/') + "/" + className + ".java",
                    variantSource(API_PACKAGE, feature, className, defaultValue, true));
        }
        IsolatedModuleCompiler.CompileOutcome outcome = compiler().attemptCompile(
                "api-" + flagKey + (defaultValue == null ? "" : "-defaulted"), sources, List.of());
        // The compilability of this module is the promise the first scenario of this
        // feature observes directly. It is asserted here too, rather than left to the
        // fixture substrate, so a missing declaration reads as the product behaviour it is
        // and not as a broken oracle.
        assertThat(outcome.exitCode())
                .as("""
                        WHAT: the published module for %s feature '%s', which declares itself \
                        cross-module, did not compile. javac said:
                        %s
                        WHY: this scenario is about what STARTUP decides for such a feature, \
                        and it cannot be asked until the feature's own module can be built at \
                        all. That is the same promise the compile-time scenarios of this \
                        feature observe: a REQUIRED feature that declares its variants arrive \
                        from other modules compiles, with a warning.
                        HOW: read the declaration '%s' on the @Feature interface and downgrade \
                        the REQUIRED coverage ERROR to a warning, continuing into code \
                        generation.
                        """
                        .formatted(fallback, flagKey, outcome.output(), DECLARATION_KEY))
                .isZero();
        apiClasspath.add(outcome.classOutput());
    }

    /** Fixture fact: a published feature interface that declares itself cross-module. */
    private String publishedFeatureSource(String feature, String flagKey, List<String> declared,
                                          String fallback) {
        return """
                package %s;

                import com.flagzen.FallbackStrategy;
                import com.flagzen.Feature;

                @Feature(value = "%s", fallback = FallbackStrategy.%s)
                @SuppressWarnings("%s")
                public interface %s {

                    String execute();

                    enum Variant {
                        %s
                    }
                }
                """.formatted(API_PACKAGE, flagKey, fallback, DECLARATION_KEY, feature,
                        String.join(",\n        ", declared));
    }

    /** Fixture fact: a variant implementation, optionally the feature's own default. */
    private String variantSource(String packageName, String feature, String className,
                                 String value, boolean isDefault) {
        String featureImport = packageName.equals(API_PACKAGE)
                ? "" : "import %s.%s;%n".formatted(API_PACKAGE, feature);
        String defaultAnnotation = isDefault
                ? "@com.flagzen.DefaultVariant(of = %s.class)%n".formatted(feature) : "";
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
                """.formatted(packageName, featureImport, value, feature, defaultAnnotation,
                        className, feature, className);
    }

    private String lastPublishedKey() {
        List<String> keys = List.copyOf(declaredByKey.keySet());
        return keys.get(keys.size() - 1);
    }

    private List<String> messagesOf(List<? extends Diagnostic<? extends JavaFileObject>> diagnostics) {
        return diagnostics.stream().map(diagnostic -> diagnostic.getMessage(Locale.ROOT)).toList();
    }

    private String renderDiagnostics() {
        return renderDiagnostics(compilation);
    }

    private String renderDiagnostics(Compilation subject) {
        List<String> messages = subject.diagnostics().stream()
                .map(diagnostic -> diagnostic.getKind() + ": " + diagnostic.getMessage(Locale.ROOT))
                .toList();
        return messages.isEmpty() ? "(nothing at all)" : String.join("\n---\n", messages);
    }

    private String generatedFileNames() {
        List<String> names = compilation.generatedFiles().stream().map(JavaFileObject::getName).toList();
        return names.isEmpty() ? "(nothing at all)" : String.join(", ", names);
    }

    /** "required-checkout" to "RequiredCheckout": the fixture feature name for a flag key. */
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
