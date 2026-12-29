import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The adapter of the reader engine that is compiled in. Its sources stay in app/src/engines/<id>, next to its C++ code
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("ru.vyarus.animalsniffer")
}

val readerEngine = providers.gradleProperty("readerEngine").getOrElse("crengine-ng")
val engines = rootProject.file("app/src/engines")
require(readerEngine.isNotBlank() && engines.resolve(readerEngine).isDirectory) {
    "Unknown reader engine '$readerEngine', available: ${engines.list()?.sorted()}"
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget("25")
    }
    sourceSets.main {
        kotlin.srcDir(engines.resolve("$readerEngine/kotlin"))
    }
}

dependencies {
    implementation(project(":core"))
    signature(variantOf(libs.android23.signatures) { artifactType("signature") })
}

// The build fails if something isn't in Android 6: these classes run there too
animalsniffer {
    toolVersion = libs.versions.animalSniffer.get()
    sourceSets = listOf(project.sourceSets.main.get())
}
