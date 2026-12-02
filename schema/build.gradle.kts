plugins {
    `java-library`
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

// The conformance harness (all 56 vendored scorium-spec 0.2.1 fixtures)
// lives in this module's test source set, not core's: it needs to see
// both core (parse/evaluate) and schema (Schema/NodeSchema validation)
// without a dependency cycle, and this is the only module that can.
dependencies {
    api(project(":core"))

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation(testFixtures(project(":core")))
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
    // Optional: run another conformance corpus (e.g. a spec branch's conformance/next/) instead of
    // the vendored one: ./gradlew :schema:test -PconformanceDir=/path/to/conformance/next
    providers.gradleProperty("conformanceDir").orNull?.let {
        systemProperty("scorium.conformance.dir", it)
        inputs.dir(it)
    }
}
