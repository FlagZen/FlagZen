plugins {
    `java-library`
}

dependencies {
    api(project(":flagzen-core"))

    // The bounded-memory test dispatches a real generated proxy into the collector
    testAnnotationProcessor(project(":flagzen-core"))

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.3")
    testImplementation("com.tngtech.archunit:archunit-junit5:1.4.1")
}
