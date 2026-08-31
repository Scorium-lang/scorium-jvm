plugins {
    kotlin("jvm")
}

// kotlin-ext is a thin idiomatic-Kotlin layer over core/schema -- it
// carries no evaluation or validation logic of its own, only extension
// functions and a builder DSL that delegate straight through. "One
// shared engine, not two" (see scorium-spec's ROADMAP.md family-sequence
// note for scorium-jvm).
dependencies {
    api(project(":core"))
    api(project(":schema"))

    testImplementation(platform("org.junit:junit-bom:6.1.3"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

kotlin {
    jvmToolchain(21)
}

tasks.test {
    useJUnitPlatform()
}
