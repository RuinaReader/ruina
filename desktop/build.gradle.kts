import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The app for Linux. What Android could use too belongs in :core
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
    application
}

java {
    sourceCompatibility = JavaVersion.VERSION_25
    targetCompatibility = JavaVersion.VERSION_25
}

// What is installed with the program, see ProgramFiles
val programFiles = mapOf(
    "ruina.resources" to rootProject.file("app/src/main/assets"),
    // Made by tools/engine-build/build-desktop.sh
    "ruina.engine" to rootProject.file("native-libs/desktop/linux-x86_64/libcrengine_ng_jni.so"),
    // Made by script-host/build.sh
    "ruina.scripts" to rootProject.file("native-libs/desktop/linux-x86_64/script-host")
)

kotlin {
    // Tests that :app has too
    sourceSets.test {
        kotlin.srcDir(rootProject.file("app/src/sharedTest/kotlin"))
        resources.srcDir(rootProject.file("app/src/androidTest/assets"))
    }
    compilerOptions {
        jvmTarget = JvmTarget.fromTarget("25")
    }
}

tasks.processResources {
    // The book of the opening scenes, which Android also needs before its first screen
    from(rootProject.file("app/src/main/res/drawable-nodpi")) {
        include("startup_*.webp")
        into("startup")
    }
}

application {
    mainClass = "org.eu.nl.syu.yareader.desktop.MainKt"
    // For the libraries of SQLite and the engine, and for the end of the program
    applicationDefaultJvmArgs = listOf(
        "--enable-native-access=ALL-UNNAMED",
        // For WindowMover
        "--add-exports=java.desktop/sun.awt=ALL-UNNAMED", "--add-exports=java.desktop/sun.awt.X11=ALL-UNNAMED"
    )
}

dependencies {
    implementation(project(":core"))
    implementation(project(":engine"))
    implementation(project(":ui"))
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.sqlite.bundled.jvm)

    implementation(libs.dbus.java.core)
    runtimeOnly(if (System.getProperty("os.arch") == "aarch64") libs.compose.desktop.arm64 else libs.compose.desktop.x64)
    // View models run on the thread of the window
    runtimeOnly(libs.kotlinx.coroutines.swing)
    runtimeOnly(libs.dbus.java.transport.unixsocket)
    // For iroh in :core
    runtimeOnly(libs.jna)
    // dbus-java wants a logger, and complains on the terminal without one
    runtimeOnly(libs.slf4j.nop)

    testImplementation(libs.junit)
    testImplementation(libs.compose.ui.test)
}

// The same number as on Android
val version = providers.exec {
    workingDir = rootDir
    commandLine("git", "rev-list", "--count", "HEAD")
}.standardOutput.asText.map { it.trim() }

tasks.named<JavaExec>("run") {
    systemProperties(programFiles)
    jvmArgumentProviders.add { listOf("-Druina.version=${version.get()}") }
}

// For tools/linux-package
tasks.register<Sync>("packageJars") {
    from(tasks.jar, configurations.runtimeClasspath)
    into(layout.buildDirectory.dir("package/jars"))
}

tasks.test {
    systemProperties(programFiles)
    // Whoever runs the tests may be listening to something. From the start: a player that is there already keeps its output
    systemProperty("ruina.audio.output", "null")
    jvmArgs("--enable-native-access=ALL-UNNAMED")
    // About 155 s instead of 240. More don't help: LibraryWindowTest alone takes 110 s, and a class isn't divided
    maxParallelForks = 3
}
