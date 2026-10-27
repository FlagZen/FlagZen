plugins {
    java
}

// Acceptance support: a module contributing a variant that declares its own dispatch
// ORDER to a feature whose own module is NOT ordered. The carrier a contribution
// travels on cannot hold an order, so the declared order could never be honoured.
//
// Deliberately NOT a testImplementation dependency of flagzen-acceptance-tests, for
// the same reason as fixtures-ordered-impl: the refusal is global to the JVM.
dependencies {
    api(project(":flagzen-acceptance-tests:fixtures-api"))
    annotationProcessor(project(":flagzen-core"))
}
