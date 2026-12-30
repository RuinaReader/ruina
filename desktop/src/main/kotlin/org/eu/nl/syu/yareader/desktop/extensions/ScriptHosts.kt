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

package org.eu.nl.syu.yareader.desktop.extensions

import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.LinkedBlockingQueue
import kotlin.concurrent.thread
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.extensions.ExtensionDataCalls
import org.eu.nl.syu.yareader.extensions.ExtensionEngineMissingException
import org.eu.nl.syu.yareader.extensions.ExtensionScriptException
import org.eu.nl.syu.yareader.extensions.ScriptRunner

private val log = SRLog.create("script host")

/**
 * Runs each script in a process of its own, which the kernel shuts in, see `script-host/README.md`.
 *
 * @param program the script host. Without it there are no extensions
 */
class ScriptHosts(private val program: File) : ScriptRunner.Factory, AutoCloseable {
    val isInstalled get() = program.canExecute()

    private val running: MutableSet<HostScriptRunner> = ConcurrentHashMap.newKeySet()

    /** When each extension was started, lately. For the main queue. */
    private val starts = HashMap<String, ArrayDeque<Long>>()

    override fun start(extensionId: String, listener: ScriptRunner.Listener): ScriptRunner {
        val now = Utils.uptime()
        val times = starts.getOrPut(extensionId, ::ArrayDeque)
        while (times.isNotEmpty() && now - times.first() > START_PERIOD) times.removeFirst()
        if (times.size >= MAX_STARTS) throw ExtensionScriptException("the script has ended too often, try it again in a minute")
        times += now
        return try {
            HostScriptRunner(program, extensionId, listener, running::remove).also(running::add)
        } catch (e: IOException) {
            log.error("cannot start the script host", e)
            throw ExtensionEngineMissingException(e)
        }
    }

    /** Kills all that are left. */
    override fun close() = running.toList().forEach { it.end(isHanging = false) }

    private companion object {
        const val START_PERIOD = 60_000L
        const val MAX_STARTS = 10
    }
}

/** One process with the script of one extension. The app treats it as hostile, as the script may have broken out of the engine. */
internal class HostScriptRunner(
    program: File,
    private val extensionId: String,
    private val listener: ScriptRunner.Listener,
    private val onEnd: (HostScriptRunner) -> Unit
) : ScriptRunner {
    private val main = TaskQueues.main
    private val process: Process = ProcessBuilder(program.path).redirectError(ProcessBuilder.Redirect.DISCARD).apply { environment().clear() }.start()
    private val writer = HostWriter(process.outputStream)

    /** What the host has still to do. It reads the next only when the one before is done, so writing can take as long as a script. */
    private val waiting = LinkedBlockingQueue<() -> Unit>()
    private val results = ConcurrentHashMap<Int, (String?) -> Unit>()

    /** For the main queue. */
    private var lastId = 0

    /** Messages of the app, each of which allows some about problems. */
    @Volatile
    private var sent = 0

    @Volatile
    override var isLeaving = false
        private set

    @Volatile
    private var isEnded = false

    init {
        thread(name = "script $extensionId", isDaemon = true, block = ::listen)
        thread(name = "script input $extensionId", isDaemon = true, block = ::write)
    }

    override fun load(runtime: String, config: String, script: String, onResult: (String?) -> Unit) =
        send(onResult) { HostMessage('L', it, LANGUAGE.matchEntire(java.util.Locale.getDefault().toLanguageTag())?.value ?: "en", runtime, config, script) }

    override fun evaluate(code: String, onResult: ((String?) -> Unit)?) = send(onResult ?: {}) { HostMessage('E', it, code) }

    private fun send(onResult: (String?) -> Unit, message: (id: Int) -> HostMessage) {
        val id = ++lastId
        waiting += {
            val next = message(id)
            if (writer.fits(next)) {
                // Not before it is its turn: a host that has been taken over could answer what it can't know yet
                results[id] = onResult
                sent++
                writer.write(next)
            } else {
                main.post { if (!isEnded) onResult(null) }
            }
        }
    }

    override fun end(isHanging: Boolean) {
        isEnded = true
        process.destroyForcibly()
        // Wakes the thread that waits for the next one
        waiting += {}
        onEnd(this)
    }

    private fun write() {
        try {
            while (!isEnded) waiting.take()()
        } catch (_: IOException) {
            // The host has ended, and the other thread knows why
        } catch (e: Exception) {
            log.error("$extensionId: can't write to the script host", e)
            // The other thread tells that it has ended
            process.destroyForcibly()
        }
    }

    private fun answer(id: Int, value: String?) {
        val onResult = results.remove(id) ?: throw HostileHostException("a result that nobody waits for")
        main.post { if (!isEnded) onResult(value) }
    }

    private fun listen() {
        var isAtFault = false
        val reason: ExtensionScriptException = try {
            val reader = HostReader(process.inputStream)
            begin(reader.read())
            while (true) take(reader.read())
            @Suppress("UNREACHABLE_CODE") error("it never gets here")
        } catch (e: HostileHostException) {
            isAtFault = true
            log.error("$extensionId: ${e.message}")
            ExtensionScriptException("the script was stopped, because it has tried to get out")
        } catch (e: UnsafeHostException) {
            log.error("$extensionId: the script host can't be used: ${e.message}")
            ExtensionEngineMissingException(e)
        } catch (_: IOException) {
            // The app may have done that itself
            if (isEnded) return
            process.destroyForcibly()
            val status = process.waitFor()
            log.error("$extensionId: the script host has ended with $status")
            isAtFault = status == FORBIDDEN_CALL
            ExtensionScriptException(if (isAtFault) "the script was stopped, because it has tried to get out" else "the script has crashed")
        }
        isLeaving = true
        process.destroyForcibly()
        main.post { if (!isEnded) listener.onLost(reason, isAtFault) }
    }

    private fun begin(hello: HostMessage) {
        if (hello.type == 'X') throw UnsafeHostException(hello.fields[0])
        if (hello.type != 'H' || hello.id != PROTOCOL) throw UnsafeHostException("it is of another version")
        checkWalls()
        main.post { if (!isEnded) listener.onReady() }
    }

    /** The host says that it is shut in, but a wrong build would say so as well. */
    private fun checkWalls() {
        val status = try {
            File("/proc/${process.pid()}/status").readLines().associate { it.substringBefore(':') to it.substringAfter(':').trim() }
        } catch (e: IOException) {
            throw UnsafeHostException("its state can't be read: ${e.message}")
        }
        for ((name, value) in WALLS) if (status[name] != value) throw UnsafeHostException("$name is ${status[name]} and not $value")
    }

    private var calls = 0
    private var problems = 0

    private fun take(message: HostMessage) {
        if (sent == 0) throw HostileHostException("it talks before there is a script")
        when (message.type) {
            'C' -> {
                if (message.id != ++calls) throw HostileHostException("a call out of order")
                val (kind, name, first, second) = message.fields
                val answer = when (kind) {
                    "send" -> listener.bridge.send(name, first, second)
                    "data" -> listener.bridge.data(name, first, second)
                    "start" -> listener.bridge.start(name, first, second)
                    else -> throw HostileHostException("a call of an unknown kind")
                }
                // Not behind what waits: the host is in the middle of that
                if (!writer.write(HostMessage('A', message.id, answer))) {
                    val problem = "there is too much data"
                    writer.write(HostMessage('A', message.id, if (kind == "data") ExtensionDataCalls.ERROR + problem else problem))
                }
            }
            'R' -> {
                val (isDone, text) = message.fields
                if (isDone != "0" && isDone != "1") throw HostileHostException("a result that is neither good nor bad")
                if (isDone == "0") tellProblem(text)
                answer(message.id, text.takeIf { isDone == "1" })
            }
            'P' -> {
                if (++problems > sent.toLong() * MAX_PROBLEMS) throw HostileHostException("too many problems")
                tellProblem(message.fields[0])
            }
            else -> throw HostileHostException("a message '${message.type}' at the wrong time")
        }
    }

    private fun tellProblem(text: String) = text.take(MAX_PROBLEM_LENGTH).let { main.post { if (!isEnded) listener.onProblem(it) } }

    /** The fault lies with the system or the program, not with the script, which hasn't been sent yet. */
    private class UnsafeHostException(message: String) : Exception(message)

    private companion object {
        const val PROTOCOL = 1

        /** Killed by SIGSYS */
        const val FORBIDDEN_CALL = 128 + 31
        const val MAX_PROBLEMS = 100
        const val MAX_PROBLEM_LENGTH = 8000
        val LANGUAGE = Regex("[A-Za-z0-9-]{1,100}")
        val WALLS = mapOf("Seccomp" to "2", "NoNewPrivs" to "1", "Threads" to "1") + listOf("CapInh", "CapPrm", "CapEff", "CapAmb").associateWith { "0000000000000000" }
    }
}
