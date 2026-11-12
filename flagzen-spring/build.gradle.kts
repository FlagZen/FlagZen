plugins {
    `java-library`
}

dependencies {
    api(project(":flagzen-core"))
    compileOnly("org.springframework.boot:spring-boot-autoconfigure:3.4.3")
    compileOnly("org.springframework:spring-context:6.2.3")
    compileOnly("org.slf4j:slf4j-api:2.0.16")

    // The unit tests dispatch real generated proxies; two test features share a simple name
    testAnnotationProcessor(project(":flagzen-core"))

    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:3.4.3"))
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("org.springframework.boot:spring-boot-autoconfigure")
    testImplementation("org.springframework:spring-context")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}
