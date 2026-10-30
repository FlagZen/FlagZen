plugins {
    java
}

dependencies {
    implementation(project(":flagzen-core"))
    implementation(project(":flagzen-test"))
    implementation(project(":flagzen-env"))
    implementation(project(":flagzen-key-mapping"))
    implementation(project(":flagzen-hooks"))
    // Spring and OpenFeature examples need optional deps
    compileOnly(project(":flagzen-spring"))
    compileOnly(project(":flagzen-openfeature"))

    annotationProcessor(project(":flagzen-core"))

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.3")
    testImplementation(project(":flagzen-test"))
    testImplementation(project(":flagzen-env"))
    // The Spring composition example runs a real application context
    testAnnotationProcessor(project(":flagzen-core"))
    testImplementation(project(":flagzen-spring"))
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:3.4.3"))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-autoconfigure")
    // Provider adapters: the how-to samples run against in-process SDK backends
    testImplementation(project(":flagzen-launchdarkly"))
    testImplementation("com.launchdarkly:launchdarkly-java-server-sdk:7.13.1")
    testImplementation(project(":flagzen-togglz"))
    testImplementation("org.togglz:togglz-core:4.4.0")
    testImplementation(project(":flagzen-openfeature"))
    testImplementation("dev.openfeature:sdk:1.12.2")
}
