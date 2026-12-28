import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Nothing in here may need Android
plugins {
    id("org.jetbrains.kotlin.jvm")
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
    testImplementation(libs.junit)
}
