plugins {
    application
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    implementation(project(":core"))
    implementation(project(":schema"))
}

application {
    mainClass.set("io.github.scoriumlang.scorium.examples.embedding.EmbeddingExample")
}
