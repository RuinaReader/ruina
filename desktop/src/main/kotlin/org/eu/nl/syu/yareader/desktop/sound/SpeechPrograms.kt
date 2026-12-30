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

package org.eu.nl.syu.yareader.desktop.sound

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.tts.SpeechProblem
import java.io.IOException
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Speaking isn't possible, for a reason that the user can be told. */
internal class SpeechException(val problem: SpeechProblem, cause: Throwable? = null) : Exception(problem.name, cause)

/**
 * How speech-dispatcher is found and started.
 *
 * @param variables the environment for it. Everything is looked up in here, so tests can stay away from the user's service.
 */
internal class SpeechPrograms(
    val variables: Map<String, String> = System.getenv(),
    private val program: List<String> = listOf("speech-dispatcher"),
    private val systemConfiguration: Path = Path.of("/etc/speech-dispatcher"),
) {
    val runtimeFolder: Path? = folder("XDG_RUNTIME_DIR")
    private val home: Path? = folder("HOME")

    private fun folder(variable: String): Path? = variables[variable]?.takeIf { it.startsWith('/') }?.let { Path.of(it) }

    /** Where the system's service listens. Its variable may also name a computer in the network, which the app doesn't use. */
    fun systemSocket(): Path? {
        val address = variables["SPEECHD_ADDRESS"].orEmpty()
        if (address.startsWith("unix_socket:/")) return Path.of(address.removePrefix("unix_socket:"))
        val folder = runtimeFolder ?: folder("XDG_CACHE_HOME") ?: home?.resolve(".cache") ?: return null
        return folder.resolve("speech-dispatcher/speechd.sock")
    }

    fun hasPipeWire(): Boolean {
        val folder = folder("PIPEWIRE_RUNTIME_DIR") ?: runtimeFolder ?: return false
        return Files.exists(folder.resolve(variables["PIPEWIRE_REMOTE"]?.ifEmpty { null } ?: "pipewire-0"))
    }

    /** The user's configuration if there is one, otherwise the system's. */
    fun configuration(): Path? {
        val own = (folder("XDG_CONFIG_HOME") ?: home?.resolve(".config"))?.resolve("speech-dispatcher")
        return listOfNotNull(own, systemConfiguration).firstOrNull { Files.isReadable(it.resolve("speechd.conf")) }
    }

    fun start(vararg arguments: String): Process {
        val builder = ProcessBuilder(program + arguments).redirectErrorStream(true)
        builder.environment().run {
            clear()
            putAll(variables)
        }
        try {
            return builder.start().also { it.outputStream.close() }
        } catch (e: IOException) {
            throw SpeechException(if (isLocked()) SpeechProblem.NOT_ALLOWED else SpeechProblem.NOT_INSTALLED, e)
        }
    }

    /** The program is there, but its file isn't one that may be run. */
    private fun isLocked(): Boolean {
        val name = program.first()
        val places = if ('/' in name) listOf(Path.of(name)) else variables["PATH"].orEmpty().split(':').filter { it.startsWith('/') }.map { Path.of(it, name) }
        return places.any { Files.isRegularFile(it) && !Files.isExecutable(it) }
    }

    /** The first line of `--version`, or null. */
    suspend fun version(): String? = withContext(Dispatchers.IO) {
        try {
            val process = start("--version")
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return@withContext null
            }
            process.inputReader().readLine()?.trim()?.ifEmpty { null }
        } catch (_: SpeechException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    /** Connects to the system's service, and starts it if it isn't running, as other programs do. */
    suspend fun connectToSystem(): SsipConnection {
        val socket = systemSocket() ?: throw SpeechException(SpeechProblem.NOT_WORKING)
        try {
            return SsipConnection.open(socket)
        } catch (_: IOException) {
        }
        withContext(Dispatchers.IO) {
            val process = start("--spawn")
            if (!process.waitFor(10, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                throw SpeechException(SpeechProblem.NOT_WORKING)
            }
            // Not to the end of it: the service that has just been started may still hold it open
            val output = process.inputStream.run { String(readNBytes(available())) }
            if (process.exitValue() != 0 && "disabled in configuration" in output) throw SpeechException(SpeechProblem.SWITCHED_OFF)
        }
        return connect(socket) { true } ?: throw SpeechException(SpeechProblem.NOT_WORKING)
    }

    /** Tries for some seconds, as long as [isWorthIt]. */
    suspend fun connect(socket: Path, isWorthIt: () -> Boolean): SsipConnection? {
        val end = System.nanoTime() + 5_000_000_000L
        while (System.nanoTime() < end && isWorthIt()) {
            try {
                return SsipConnection.open(socket)
            } catch (_: IOException) {
                delay(30)
            }
        }
        return null
    }
}
