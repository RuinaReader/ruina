/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */

package org.eu.nl.syu.yareader.desktop

import java.io.File
import java.util.concurrent.TimeUnit

/** Runs an object of these tests that has a `main` as a program of its own, which can be killed. */
class OtherProgram(main: Any, vararg args: String, folder: File? = null, environment: Map<String, String> = emptyMap()) : AutoCloseable {

    val process: Process = ProcessBuilder(
        File(System.getProperty("java.home"), "bin/java").path,
        "--enable-native-access=ALL-UNNAMED", "-Xmx128m", "-XX:TieredStopAtLevel=1",
        "-cp", System.getProperty("java.class.path").split(File.pathSeparator).joinToString(File.pathSeparator) { File(it).absolutePath },
        // As this one was started: they say where the engine is
        *System.getProperties().filter { "${it.key}".startsWith("ruina.") }.map { "-D${it.key}=${it.value}" }.toTypedArray(),
        main.javaClass.name, *args
    ).directory(folder).apply { environment().putAll(environment) }.redirectError(ProcessBuilder.Redirect.INHERIT).start()

    private val output = process.inputReader()

    /** Null at the end of the program. */
    fun readLine(): String? = output.readLine()

    fun readAll(): List<String> = output.readLines()

    // By its handle, because Process.destroy() also throws away what the program has printed

    /** As `kill -9`. */
    fun kill() {
        process.toHandle().destroyForcibly()
        process.waitFor()
    }

    /** SIGTERM, as at a shutdown of the computer. */
    fun askToEnd() {
        process.toHandle().destroy()
    }

    fun waitForStatus(): Int {
        check(process.waitFor(20, TimeUnit.SECONDS)) { "the program doesn't end" }
        return process.exitValue()
    }

    override fun close() = kill()
}
