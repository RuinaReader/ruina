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

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.tts.SpeechProblem
import java.io.File
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.FileVisitOption
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.TimeUnit
import kotlin.io.path.isDirectory
import kotlin.io.path.name

/**
 * A speech-dispatcher only for the app. It has the user's voices and settings, but its sound output is PipeWire, with which
 * the end of every sentence is reported. The system's service isn't touched.
 *
 * Everything it needs is in a folder of its own in the runtime folder, which exists in memory and only until the user logs out.
 */
internal class OwnSpeechService private constructor(private val process: Process, private val folder: Path, private val socket: Path) : AutoCloseable {
    @Volatile
    var hasNoSound = false
        private set

    /** Called when it turns out that the service can't open its sound output. */
    @Volatile
    var onNoSound: () -> Unit = {}

    val isRunning: Boolean get() = process.isAlive

    init {
        Thread({
            try {
                // It has to be read in any case, or the service stops when the pipe is full
                process.inputReader().forEachLine {
                    if (NO_SOUND in it) {
                        hasNoSound = true
                        onNoSound()
                    }
                }
            } catch (_: IOException) {
            }
        }, "speech service output").apply {
            isDaemon = true
            start()
        }
    }

    suspend fun connect(programs: SpeechPrograms): SsipConnection =
        programs.connect(socket) { process.isAlive } ?: throw SpeechException(SpeechProblem.NOT_WORKING)

    override fun close() {
        process.destroy()
        // If its sound output hangs it doesn't end by itself
        if (!process.waitFor(500, TimeUnit.MILLISECONDS)) process.destroyForcibly().waitFor(1, TimeUnit.SECONDS)
        folder.toFile().deleteRecursively()
    }

    companion object {
        /** After this time without a client it ends: that is how it goes away if the app has crashed. */
        private const val IDLE_SECONDS = "10"

        private const val NO_SOUND = "Opening audio failed"

        /** @throws SpeechException if it isn't possible here. */
        suspend fun start(programs: SpeechPrograms): OwnSpeechService = withContext(Dispatchers.IO) {
            val configuration = programs.configuration()
            val runtime = programs.runtimeFolder
            if (configuration == null || runtime == null || !programs.hasPipeWire()) throw SpeechException(SpeechProblem.NOT_WORKING)
            val parent = runtime.resolve("ruina")
            // With the number of the process, so that a service left by a crash is never in the way
            val folder = parent.resolve("speech-${ProcessHandle.current().pid()}-${System.nanoTime().toString(36)}")
            try {
                removeLeftovers(parent)
                val copy = folder.resolve("config")
                copyConfiguration(configuration, copy)
                val socket = folder.resolve("speechd.sock")
                // This folder must not exist. Then the service writes its log to its output, where the app looks for NO_SOUND
                val log = folder.resolve("no-log")
                val process = programs.start(
                    "--run-single", "--timeout", IDLE_SECONDS, "--communication-method", "unix_socket", "--socket-path", "$socket",
                    "--config-dir", "$copy", "--log-dir", "$log", "--pid-file", "${folder.resolve("pid")}",
                    "--log-level", "1"
                )
                OwnSpeechService(process, folder, socket)
            } catch (e: Exception) {
                folder.toFile().deleteRecursively()
                if (e is CancellationException || e is SpeechException) throw e
                throw SpeechException(SpeechProblem.NOT_WORKING, e)
            }
        }

        private fun removeLeftovers(parent: Path) {
            for (old in parent.toFile().listFiles { it: File -> it.name.startsWith("speech-") }.orEmpty()) {
                val pid = old.name.split('-').getOrNull(1)?.toLongOrNull() ?: continue
                if (ProcessHandle.of(pid).isEmpty) old.deleteRecursively()
            }
        }

        /** Copied at each start, so that later changes of the user count. */
        internal fun copyConfiguration(from: Path, to: Path) {
            Files.createDirectories(to)
            // Links are followed, because many people keep their settings elsewhere
            Files.walk(from, 5, FileVisitOption.FOLLOW_LINKS).use { files ->
                for (file in files) {
                    val target = to.resolve(from.relativize(file).toString())
                    when {
                        file.isDirectory() -> Files.createDirectories(target)
                        !Files.isRegularFile(file) || !Files.isReadable(file) -> Unit
                        file.name == "speechd.conf" && file.parent == from -> {
                            // Whatever its encoding is, this gives the same bytes back
                            val text = Files.readString(file, StandardCharsets.ISO_8859_1)
                            Files.writeString(target, withPipeWire(text), StandardCharsets.ISO_8859_1)
                        }
                        // Voices can lie beside the settings
                        Files.size(file) > 1_000_000 -> Files.createSymbolicLink(target, file.toRealPath())
                        else -> Files.copy(file, target)
                    }
                }
            }
        }

        /** At the end, so that it also counts more than what other files say that are included. */
        internal fun withPipeWire(configuration: String): String =
            configuration.lines().filterNot { it.trimStart().startsWith("AudioOutputMethod", ignoreCase = true) }
                .joinToString("\n").trimEnd() + "\nAudioOutputMethod \"pipewire\"\n"
    }
}
