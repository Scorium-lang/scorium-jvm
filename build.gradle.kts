plugins {
    id("com.diffplug.spotless") version "8.10.1" apply false
    kotlin("jvm") version "2.4.10" apply false
}

allprojects {
    group = "io.github.scorium-lang"
    version = "0.1.0"

    repositories {
        mavenCentral()
    }
}

subprojects {
    apply(plugin = "com.diffplug.spotless")

    configure<com.diffplug.gradle.spotless.SpotlessExtension> {
        java {
            target("src/*/java/**/*.java")
            googleJavaFormat("1.36.1")
        }
        kotlin {
            target("src/*/kotlin/**/*.kt")
            ktlint("1.8.0")
        }
        kotlinGradle {
            target("*.gradle.kts")
            ktlint("1.8.0")
        }
    }
}
