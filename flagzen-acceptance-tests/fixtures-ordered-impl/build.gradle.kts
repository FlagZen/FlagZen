plugins {
    java
}

// Acceptance support: a module contributing a variant to a CONDITION-ORDERED feature
// it can see only as a compiled jar. Its contribution can never be evaluated, so the
// oracle expects startup to refuse it.
//
// Deliberately NOT a testImplementation dependency of flagzen-acceptance-tests: the
// refusal is global to the JVM that builds the catalog, so installing this module on
// the shared test runtime would refuse startup for every other scenario in the suite.
// Its artifact reaches only the one child JVM the scenario launches.
dependencies {
    api(project(":flagzen-acceptance-tests:fixtures-ordered-api"))
    annotationProcessor(project(":flagzen-core"))
}
