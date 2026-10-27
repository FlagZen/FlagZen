plugins {
    java
}

dependencies {
    testImplementation(project(":flagzen-core"))
    testImplementation(project(":flagzen-hooks"))
    testImplementation(project(":flagzen-env"))
    testImplementation(project(":flagzen-test"))
    testImplementation(project(":flagzen-spring"))
    testImplementation(project(":flagzen-openfeature"))
    // Cross-module acceptance fixtures: separate Gradle subprojects so the
    // variant is genuinely compiled in a different module than its feature.
    testImplementation(project(":flagzen-acceptance-tests:fixtures-api"))
    testImplementation(project(":flagzen-acceptance-tests:fixtures-impl-a"))
    testImplementation("dev.openfeature:sdk:1.12.2")
    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("io.cucumber:cucumber-java:7.22.0")
    testImplementation("io.cucumber:cucumber-junit-platform-engine:7.22.0")

    testImplementation("org.assertj:assertj-core:3.27.3")
    testImplementation("com.google.testing.compile:compile-testing:0.23.0")
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:3.4.3"))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-autoconfigure")
    testImplementation("org.springframework:spring-context")
}

tasks.withType<Test> {
    useJUnitPlatform()
    // Declared inputs for the cross-module admission oracle, which compiles fixture
    // modules of its own (see IsolatedModuleCompiler). Both are passed explicitly rather
    // than read from the ambient environment: java.class.path is not usable here because
    // Gradle may shorten a test worker's class path to a manifest-only jar, and an
    // ambient work directory would leave class output outside `clean`'s reach.
    systemProperty("flagzen.acceptance.compilerClasspath", sourceSets.test.get().runtimeClasspath.asPath)
    systemProperty(
        "flagzen.acceptance.isolatedWorkDir",
        layout.buildDirectory.dir("isolated-modules").get().asFile.absolutePath
    )
    systemProperty("cucumber.features", listOf(
        rootProject.projectDir.resolve("tests/acceptance/flagzen").absolutePath,
        rootProject.projectDir.resolve("tests/acceptance/flagzen-eval-context").absolutePath,
        rootProject.projectDir.resolve("tests/acceptance/flagzen-typed-variants").absolutePath,
        rootProject.projectDir.resolve("tests/acceptance/flagzen-env").absolutePath,
        rootProject.projectDir.resolve("tests/acceptance/flagzen-multi-value-variant").absolutePath,
        rootProject.projectDir.resolve("tests/acceptance/flagzen-spring").absolutePath,
        rootProject.projectDir.resolve("tests/acceptance/flagzen-openfeature").absolutePath,
        rootProject.projectDir.resolve("tests/acceptance/flagzen-hooks").absolutePath,
        rootProject.projectDir.resolve("tests/acceptance/flagzen-cross-module").absolutePath
    ).joinToString(","))
    systemProperty("cucumber.glue", "com.flagzen.acceptance.steps")
    systemProperty("cucumber.plugin", "pretty")
    systemProperty("cucumber.filter.tags", "not @pending and not @spring-test")
}
