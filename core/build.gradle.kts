import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Shared by Android and the desktop. Nothing in here may need Android, Compose or Swing
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("ru.vyarus.animalsniffer")
    id("org.jetbrains.kotlin.plugin.serialization")
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget("25")
    }
}

dependencies {
    api(project(":genrescollection"))
    api(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
    signature(variantOf(libs.android23.signatures) { artifactType("signature") })
}

// The build fails if something isn't in Android 6: these classes run there too
animalsniffer {
    toolVersion = libs.versions.animalSniffer.get()
    sourceSets = listOf(project.sourceSets.main.get())
}
