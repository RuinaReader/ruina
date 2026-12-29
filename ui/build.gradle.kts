import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The screens that Android and Linux share, with their texts, icons and colours
plugins {
    id("org.jetbrains.kotlin.multiplatform")
    id("com.android.kotlin.multiplatform.library")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("org.jetbrains.compose")
}

kotlin {
    android {
        namespace = "org.eu.nl.syu.yareader.ui"
        compileSdk = 36
        minSdk = 23
        // The texts and pictures are packed as they are for Linux
        androidResources.enable = true
        compilerOptions.jvmTarget = JvmTarget.fromTarget("25")
    }
    jvm("desktop") {
        compilerOptions.jvmTarget = JvmTarget.fromTarget("25")
    }
    sourceSets {
        // The way back
        all { languageSettings.optIn("androidx.compose.ui.ExperimentalComposeUiApi") }
        commonMain.dependencies {
            api(project(":core"))
            api(libs.compose.runtime)
            api(libs.compose.foundation)
            api(libs.compose.ui)
            api(libs.compose.material3)
            api(libs.compose.material)
            api(libs.compose.backhandler)
            api(libs.compose.resources)
            api(libs.compose.viewmodel)
            api(libs.compose.navigation)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.material.color.utilities)
            implementation(libs.zxing.core)
        }
        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.camera.camera2)
            implementation(libs.androidx.camera.lifecycle)
            implementation(libs.androidx.camera.view)
        }
        getByName("desktopTest").dependencies {
            implementation(libs.junit)
            runtimeOnly(if (System.getProperty("os.arch") == "aarch64") libs.compose.desktop.arm64 else libs.compose.desktop.x64)
        }
    }
}

compose.resources {
    publicResClass = true
    packageOfResClass = "org.eu.nl.syu.yareader.ui.resources"
}
