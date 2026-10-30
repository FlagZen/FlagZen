plugins {
    `java-library`
}

dependencies {
    api(project(":flagzen-core"))
    implementation("dev.openfeature:sdk:1.12.2")

    testImplementation(platform("org.junit:junit-bom:5.11.4"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
    testImplementation("org.assertj:assertj-core:3.27.3")
}
