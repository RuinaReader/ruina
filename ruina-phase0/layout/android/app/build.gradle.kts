import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins { id("com.android.application") }

android {
    namespace = "phase0.layoutdump"
    compileSdk = 36
    defaultConfig {
        applicationId = "phase0.layoutdump"
        minSdk = 23
        targetSdk = 35
        ndk { abiFilters += "arm64-v8a" }
        externalNativeBuild { cmake {
            // As in the app's release build. ninja with two jobs: see scripts/build.sh
            arguments += "-DCRENGINE_NG_COMMON_PREFIX_PATH=${file("../../native-src/native-libs/image").canonicalPath}"
            arguments += "-DCMAKE_BUILD_TYPE=Release"
            arguments += "-DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON"
            arguments += "-DCMAKE_JOB_POOLS=two=2"
            arguments += "-DCMAKE_JOB_POOL_COMPILE=two"
            arguments += "-DCMAKE_JOB_POOL_LINK=two"
        } }
    }
    // Like the app's "fast" build: a release build without R8, signed with the debug key
    buildTypes { release { isMinifyEnabled = false; signingConfig = signingConfigs.getByName("debug") } }
    externalNativeBuild { cmake { path = file("src/main/cpp/CMakeLists.txt") } }
    sourceSets.getByName("main").kotlin.directories.add("../../shared")
    androidResources { noCompress += listOf("css", "pattern", "ttf") }
    lint { checkReleaseBuilds = false; abortOnError = false }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_25; targetCompatibility = JavaVersion.VERSION_25 }
}
kotlin { compilerOptions { jvmTarget = JvmTarget.JVM_25 } }
dependencies { implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0") }
