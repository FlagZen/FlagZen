plugins {
    java
}

// Acceptance support: the "api module" half of the CONDITION-ORDERED cross-module
// fixture pair. It owns a @Feature whose own module declares an ORDERED variant, so
// its generated proxy is the baked, predicate-chain shape rather than the map shape.
//
// Unlike the contributing modules, this one IS an ordinary test dependency of
// flagzen-acceptance-tests: a refusal needs both sides, so the api alone is inert on
// the shared test runtime, while every offending contributor stays off it.
dependencies {
    api(project(":flagzen-core"))
    annotationProcessor(project(":flagzen-core"))
}
