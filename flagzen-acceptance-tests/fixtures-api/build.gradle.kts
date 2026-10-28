plugins {
    java
}

// Acceptance support: the "api module" half of the cross-module fixture pair.
// It owns the @Feature interface and carries the FlagZen annotation processor,
// so its generated metadata is produced exactly as a real library module's is.
dependencies {
    api(project(":flagzen-core"))
    annotationProcessor(project(":flagzen-core"))
}
