plugins {
    java
}

// Artifacts of the cross-module modules whose contribution the condition-ordered
// oracle expects startup to REFUSE. They are resolved, never put on the test runtime
// classpath: the refusal is global to the JVM that builds the feature catalog, so a
// permanently installed offender would refuse startup for every other scenario in
// this suite. Each scenario hands exactly the artifacts it wants to be judged on to a
// child JVM (see CrossModuleStartupHarness).
val orderedContributorFixture: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}
val conditionedContributorFixture: Configuration by configurations.creating {
    isCanBeConsumed = false
    isCanBeResolved = true
}

dependencies {
    orderedContributorFixture(project(":flagzen-acceptance-tests:fixtures-ordered-impl"))
    conditionedContributorFixture(project(":flagzen-acceptance-tests:fixtures-conditioned-impl"))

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
    // The condition-ordered api half is inert on its own: a refusal needs a
    // contributor too, and every contributor is kept off this classpath above.
    testImplementation(project(":flagzen-acceptance-tests:fixtures-ordered-api"))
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
    // Declared inputs for the condition-ordered refusal oracle, which starts the
    // application in a child JVM with exactly one offending module added. Resolved in
    // doFirst so configuration never forces resolution, and declared as task
    // dependencies so the fixture jars exist before the first scenario runs.
    dependsOn(orderedContributorFixture, conditionedContributorFixture)
    doFirst {
        systemProperty("flagzen.acceptance.orderedContributorClasspath", orderedContributorFixture.asPath)
        systemProperty("flagzen.acceptance.conditionedContributorClasspath", conditionedContributorFixture.asPath)
    }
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
