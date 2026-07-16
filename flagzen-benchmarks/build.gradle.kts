plugins {
    java
    id("me.champeau.jmh") version "0.7.3"
}

dependencies {
    implementation(project(":flagzen-core"))
    annotationProcessor(project(":flagzen-core"))
}

jmh {
    resultFormat.set("JSON")
}
