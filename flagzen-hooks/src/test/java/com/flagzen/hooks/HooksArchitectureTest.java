package com.flagzen.hooks;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Architecture rules for flagzen-hooks production code (test classes excluded).
 *
 * <p>Contract set from the feature delta (Architecture &amp; Contract Tests):
 * extension modules depend inward on core only (ADR-005/ADR-028), the internal
 * notifier stays internal, and the zero-reflection constitution extends to the
 * hooks module. The internal rule is stated stronger than the declared minimum
 * ("public API does not reference com.flagzen.internal"): the module currently
 * has NO dependency on com.flagzen.internal at all, so the rule pins that.
 */
@AnalyzeClasses(packages = "com.flagzen.hooks", importOptions = ImportOption.DoNotIncludeTests.class)
class HooksArchitectureTest {

    @ArchTest
    static final ArchRule dependsOnlyOnCoreAndJdk =
            classes().that().resideInAPackage("com.flagzen.hooks..")
                    .should().onlyDependOnClassesThat().resideInAnyPackage("com.flagzen..", "java..")
                    .because("extension modules depend inward on flagzen-core and the JDK only"
                            + " (ADR-005 module structure, ADR-028 zero new runtime deps)");

    @ArchTest
    static final ArchRule doesNotReferenceCoreInternals =
            noClasses().that().resideInAPackage("com.flagzen.hooks..")
                    .should().dependOnClassesThat().resideInAPackage("com.flagzen.internal..")
                    .because("the DispatchHookNotifier composite stays core-internal; hooks consume"
                            + " only the com.flagzen.spi surface");

    @ArchTest
    static final ArchRule noReflection =
            noClasses().that().resideInAPackage("com.flagzen.hooks..")
                    .should().dependOnClassesThat().resideInAPackage("java.lang.reflect..")
                    .because("the zero-reflection constitution covers extension modules too");
}
