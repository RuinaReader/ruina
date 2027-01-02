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

// The reader engine: the name of a folder in src/engines. Only this one is compiled into the app.
val readerEngine = providers.gradleProperty("readerEngine").getOrElse("crengine-ng")
val readerEngineDir = file("src/engines/$readerEngine")
require(readerEngine.isNotBlank() && readerEngineDir.isDirectory) {
    "Unknown reader engine '$readerEngine', available: ${file("src/engines").list()?.sorted()}"
}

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

    // Tests that need Android, see tools/device-tests.sh. They run in an app of their own.
    val isForDeviceTests = project.findProperty("deviceTests") == "true"
    if (isForDeviceTests) testBuildType = "fast"

    val abiFilterProp = project.findProperty("android.injected.abiFilters") as? String

    // The key of Ruina, never in the repository: see "Signing" in BUILDING.md. All builds that have it use it,
    // so each installs over the others. The app of the device tests doesn't need it.
    val ruinaSigning = providers.gradleProperty("ruinaKeystore").orNull
        ?.takeUnless { isForDeviceTests }
        ?.let { path ->
            signingConfigs.create("ruina") {
                val password = providers.gradleProperty("ruinaKeystorePassword").getOrElse(System.getenv("RUINA_PASS"))
                storeFile = file(path)
                storePassword = password
                keyAlias = providers.gradleProperty("ruinaKeyAlias").getOrElse("ruina")
                keyPassword = password
            }
        }

    defaultConfig {
        applicationId = if (isForDeviceTests) "org.eu.nl.syu.yareader.devicetest" else "org.eu.nl.syu.yareader"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        minSdk = 23
        targetSdk = 35

        // Rules of the engine, added to the ones of the build type
        file("$readerEngineDir/proguard-rules.pro").takeIf { it.exists() }?.let { proguardFiles(it) }

        if (!abiFilterProp.isNullOrEmpty()) {
            ndk {
                abiFilters += abiFilterProp.split(",").map { it.trim() }
            }
        }
    }

    buildTypes {
        release {
            // Without the key, release builds stay unsigned
            signingConfig = ruinaSigning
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
            signingConfig = ruinaSigning ?: signingConfigs.getByName("debug")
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
        create("fast") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            isDebuggable = false
            isJniDebuggable = false
            isMinifyEnabled = false
            isShrinkResources = false
            isCrunchPngs = false
            vcsInfo {
                include = false
            }
            signingConfig = ruinaSigning ?: signingConfigs.getByName("debug")
            if (abiFilterProp.isNullOrEmpty()) {
                ndk {
                    abiFilters += "arm64-v8a"
                }
            }
        }
    }

    // iroh brings its libraries for computers along
    packaging {
        resources.excludes += listOf("linux-*/**", "darwin-*/**", "win32-*/**", "computer/iroh/*.kt")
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

    // Tests that :desktop has too
    sourceSets.getByName("androidTest").kotlin.directories.add("src/sharedTest/kotlin")

    // An engine without native code has no CMakeLists.txt
    file("$readerEngineDir/cpp/CMakeLists.txt").takeIf { it.exists() }?.let { cmakeLists ->
        externalNativeBuild {
            cmake {
                path(cmakeLists)
                //version = "3.31.6"
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_25
        targetCompatibility = JavaVersion.VERSION_25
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

// Skip lintVital on the fast dev build type only; release keeps full lintVital checks.
tasks.configureEach {
    if (name.contains("Fast") && name.contains("LintVital", ignoreCase = true)) {
        enabled = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget("25")
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.fragment)
    implementation(libs.androidx.lifecycle.runtime)
    implementation(libs.androidx.work.runtime)

    // documentfile
    implementation(libs.androidx.documentfile)

    // Material design
    implementation(libs.material)

    // Compose
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.animation)
    implementation(libs.androidx.compose.material)
    implementation(libs.androidx.compose.material3)

    // Compose extensions
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)

    // Media3
    implementation(libs.androidx.media3.exoplayer)
    implementation(libs.androidx.media3.session)

    // Third-party
    implementation(libs.kotlinx.serialization.json)
    // The libraries of what :core connects devices with
    implementation(libs.iroh.android)
    // QR codes

    // Local project modules stay exactly like this!
    implementation(project(":core"))
    implementation(project(":engine"))
    implementation(project(":ui"))
    implementation(project(":mygesturedetector"))
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.ui.text)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

// These would install the app on every connected phone and remove it with its library afterwards
tasks.matching { it.name.startsWith("connected") && it.name.endsWith("AndroidTest") }.configureEach {
    doFirst { throw GradleException("Use tools/device-tests.sh: it tests on one emulator, in an app of its own") }
}
