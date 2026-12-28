import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The app for Linux. What Android could use too belongs in :core
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.serialization")
    application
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

application {
    mainClass = "org.eu.nl.syu.yareader.desktop.MainKt"
}

dependencies {
    implementation(project(":core"))
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit)
}
