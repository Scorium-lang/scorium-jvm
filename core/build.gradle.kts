plugins {
    `java-library`
    `java-test-fixtures`
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

// core has zero runtime dependencies beyond the JDK -- embedding hosts
// should never need a JSON library, a CLI framework, or anything else on
// the classpath just to call parse/evaluate/format. testFixtures is the
// one exception: a small hand-rolled JSON codec shared by this module's
// own conformance-adjacent tests and, via testFixtures, by other
// modules' tests -- never part of the published main artifact.
dependencies {
    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
