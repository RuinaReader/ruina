plugins {
    kotlin("jvm") version "2.3.10"
    id("org.jetbrains.kotlin.plugin.compose") version "2.3.10"
    id("org.jetbrains.compose") version "1.11.1"
}
sourceSets.main { java.srcDir("src/main/java") }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25) } }
java { sourceCompatibility = JavaVersion.VERSION_25; targetCompatibility = JavaVersion.VERSION_25 }
dependencies {
    implementation(compose.desktop.currentOs)
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0")
}
// The programs are started by scripts/run.sh with plain java, so no Gradle runs beside them
tasks.register("writeClasspath") {
    val files = sourceSets.main.get().runtimeClasspath
    val out = layout.buildDirectory.file("classpath.txt")
    dependsOn("classes")
    doLast { out.get().asFile.writeText(files.files.joinToString(":")) }
}
