plugins { kotlin("jvm") version "2.3.10" }
sourceSets.main { kotlin.srcDir("../shared") }
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_25) } }
dependencies { implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.10.0") }
tasks.register("writeClasspath") {
    val files = sourceSets.main.get().runtimeClasspath
    val out = layout.buildDirectory.file("classpath.txt")
    dependsOn("classes")
    doLast { out.get().asFile.writeText(files.files.joinToString(":")) }
}
