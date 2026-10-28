plugins {
    java
}

// Acceptance support: the "contributing module" half of the cross-module fixture
// pair. It depends on the api module's compiled jar and sees no @Feature source,
// which is exactly the cross-module compilation shape under test.
dependencies {
    api(project(":flagzen-acceptance-tests:fixtures-api"))
    annotationProcessor(project(":flagzen-core"))
}
