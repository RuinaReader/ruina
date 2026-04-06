import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    id("kotlin-parcelize")
}

val gitCommitCount = providers.exec {
    workingDir = rootDir
    commandLine("git", "rev-list", "--count", "HEAD")
}.standardOutput.asText.map { output ->
    output.trim().toIntOrNull() ?: 0
}!!

android {
    namespace = "org.eu.nl.syu.yareader"
    compileSdk = 36

    // Use stable version of the cregine-ng library or not
    val crengineNgUseStable = true

    // Path to binary files of the stable crengine-ng (which are built using scripts in ${topsrc}/tools/)
    val crengineNgStableBinBasePath = "${rootDir}/native-libs"
    // Path to binary files of the current/unstable crengine-ng (which are built externally)
    val crengineNgGitBinBasePath = "${rootDir}/../build-android"

    val crengineNgBinBasePath = if (crengineNgUseStable)
        crengineNgStableBinBasePath
    else
        crengineNgGitBinBasePath

    defaultConfig {
        applicationId = "org.eu.nl.syu.yareader"
        minSdk = 23
        targetSdk = 35

        val abiFilterProp = project.findProperty("android.injected.abiFilters") as? String
        if (!abiFilterProp.isNullOrEmpty()) {
            ndk {
                abiFilters += abiFilterProp.split(",").map { it.trim() }
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            externalNativeBuild {
                cmake {
                    val creCommonPath = file("${crengineNgBinBasePath}/image").canonicalPath
                    arguments += "-DCRENGINE_NG_COMMON_PREFIX_PATH=${creCommonPath}"
                    arguments += "-DCMAKE_BUILD_TYPE=Release"
                    arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
                }
            }
        }
        debug {
            isMinifyEnabled = false
            isShrinkResources = false
            isJniDebuggable = true
            isDebuggable = true
            externalNativeBuild {
                cmake {
                    val creCommonPath =
                        file("${crengineNgBinBasePath}/image-debug").canonicalPath
                    arguments += "-DCRENGINE_NG_COMMON_PREFIX_PATH=${creCommonPath}"
                    arguments += "-DCMAKE_BUILD_TYPE=Debug"
                    arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
                }
            }
            packaging {
                jniLibs.keepDebugSymbols.add("**/*.so")
            }
        }
        create("debug_strip") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
            isShrinkResources = true
            isMinifyEnabled = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        create("release_debinfo") {
            matchingFallbacks += listOf("release")
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            externalNativeBuild {
                cmake {
                    val creCommonPath =
                        file("${crengineNgBinBasePath}/image-relwithdebinfo").canonicalPath
                    arguments += "-DCRENGINE_NG_COMMON_PREFIX_PATH=${creCommonPath}"
                    arguments += "-DCMAKE_BUILD_TYPE=RelWithDebInfo"
                    arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
                }
            }
            packaging {
                jniLibs.keepDebugSymbols.add("**/*.so")
            }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    flavorDimensions += "market"
    productFlavors {
        create("default") {
            dimension = "market"
            applicationIdSuffix = ".full"
            versionNameSuffix = ""
            buildConfigField("boolean", "ENABLE_INT_FM", "true")
        }
        create("gplay") {
            dimension = "market"
            applicationIdSuffix = ".gplay"
            versionNameSuffix = " (gplay)"
            buildConfigField("boolean", "ENABLE_INT_FM", "false")
        }
        create("fdroid") {
            dimension = "market"
            applicationIdSuffix = ".fdroid"
            versionNameSuffix = " (fdroid)"
            buildConfigField("boolean", "ENABLE_INT_FM", "true")
        }
    }

    externalNativeBuild {
        cmake {
            path("src/main/cpp/CMakeLists.txt")
            //version = "3.31.6"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
}

androidComponents {
    onVariants(selector().all()) { variant ->
        variant.outputs.forEach { output ->
            output.versionCode.set(gitCommitCount)
            output.versionName.set(gitCommitCount.map { it.toString() })
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget("21")
    }
}

dependencies {
    val androidXActivityVersion = "1.13.0"
    val androidXLifecycleVersion = "2.10.0"
    val media3Version = "1.5.1"

    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.activity:activity-ktx:$androidXActivityVersion")
    implementation("androidx.fragment:fragment-ktx:1.8.9")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:$androidXLifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:$androidXLifecycleVersion")
    implementation("androidx.savedstate:savedstate-ktx:1.4.0")
    implementation("androidx.work:work-runtime-ktx:2.11.1")

    // documentfile
    implementation("androidx.documentfile:documentfile:1.1.0")
    // Material design (provides XML theme resources: Material3 styles/attrs)
    implementation("com.google.android.material:material:1.13.0")

    implementation(platform("androidx.compose:compose-bom:2026.03.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material:material")
    implementation("androidx.compose.material3:material3:1.5.0-alpha16")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:$androidXActivityVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$androidXLifecycleVersion")
    implementation("androidx.navigation:navigation-compose:2.9.7")
    implementation("androidx.media3:media3-exoplayer:$media3Version")
    implementation("androidx.media3:media3-session:$media3Version")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.8.1")

    implementation(project(":genrescollection"))
    implementation(project(":mygesturedetector"))
}
