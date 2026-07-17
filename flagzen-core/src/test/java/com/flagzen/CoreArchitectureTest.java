package com.flagzen;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

/**
 * Architecture rules for flagzen-core production code (test classes excluded).
 *
 * <p>Zero-reflection constitution: all dispatch is compile-time generated
 * (ADR-001, ADR-025 Alternative C rejection). Runtime service discovery goes
 * through {@link java.util.ServiceLoader}, which is java.util, not
 * java.lang.reflect -- so the rule needs no exception for it.
 */
@AnalyzeClasses(packages = "com.flagzen", importOptions = ImportOption.DoNotIncludeTests.class)
class CoreArchitectureTest {

    @ArchTest
    static final ArchRule noReflectionInProductionCode =
            noClasses().that().resideInAPackage("com.flagzen..")
                    .should().dependOnClassesThat().resideInAPackage("java.lang.reflect..")
                    .because("the core constitution forbids runtime reflection; dispatch and metadata"
                            + " are compile-time generated, staleness is probed via a plain SPI method"
                            + " call (ADR-025)");
}
