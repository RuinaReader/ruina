/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.extensions

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/** What a script is doing, as far as [ExtensionTasks] has to know. Called from any thread. */
internal interface ExtensionWork {
    /** Whether an action or the hook "fulfill" is running, the only times when a script may use the network. */
    fun mayUseNetwork(): Boolean

    /** Whether anything runs that may take long. */
    fun mayTakeLong(): Boolean

    /** @return null if there is no such call, or if it is for something else or has ended. */
    fun findTicket(id: String): ExtensionBookFile?

    /** @return the ticket that the hook "fulfill" is working on, or null if it isn't running. There is only one at a time. */
    fun currentTicket(): ExtensionBookFile?
}

/**
 * Does what a script can't wait for in one go: it starts a task under an id of its own, goes on, and is told later. The
 * content of an answer stays here until the script takes it with [takeBytes].
 *
 * A task belongs to what the script is doing. When that ends, so does the task.
 *
 * @param onFailure gets the reason behind an error, which the script doesn't learn. It is called on any thread.
 * @param deliver gets a JSON object as text, with the id as "task", and "value" or "error". It is called on any thread.
 */
internal class ExtensionTasks(
    private val manifest: ExtensionManifest,
    private val work: ExtensionWork,
    private val http: ExtensionHttp = ExtensionHttp(),
    private val onFailure: (Throwable) -> Unit = {},
    private val deliver: (message: String) -> Unit
) {
    private class Task(val job: Job, val isNeeded: () -> Boolean) {
        /** What the script has not taken yet. */
        @Volatile
        var bytes: ByteArray? = null
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val tasks = HashMap<String, Task>()
    private val left = AtomicInteger(MAX_TASKS)
    private var isClosed = false

    /** Before a new call. */
    fun refill() = left.set(MAX_TASKS)

    /**
     * @param options a JSON object with all but the data.
     * @param data the body of a request in Base64.
     * @return what is wrong, or an empty text if the task has been started.
     */
    fun start(name: String, options: String, data: String): String = try {
        val json = parseOptions(options)
        val id = json.text("task")
        when (name) {
            "fetch" -> {
                checkPermission()
                val request = requestOf(json, data)
                launch(id, work::mayUseNetwork) { http.send(request, FETCH_TIMEOUT, { checkHost(it, "hosts", manifest.hosts, work.currentTicket()) }) { fetch(id, it) } }
            }
            "download" -> {
                checkPermission()
                val ticket = json.text("book")
                val book = work.findTicket(ticket) ?: throw ExtensionDataException("the ticket is closed")
                val request = requestOf(json, data)
                // The user is told that this only gets a file, so it isn't a way to send something
                if (request.method != "GET" || request.headers.isNotEmpty()) throw ExtensionDataException("a download can only be a GET without headers")
                // It has as much time as the hook
                launch(id, { work.findTicket(ticket) === book }) { http.send(request, null, { checkHost(it, "downloads", manifest.downloads, book) }) { download(book, it) } }
            }
            "rsaKey" -> {
                val bits = json.number("bits").coerceIn(0, Int.MAX_VALUE.toLong()).toInt()
                launch(id, work::mayTakeLong) {
                    val pair = runDetached { ExtensionToolkit.generateRsaKey(bits) }
                    buildJsonObject {
                        put("privateKeyDer", encodeBytes(pair.private.encoded))
                        put("publicKeyDer", encodeBytes(pair.public.encoded))
                    }
                }
            }
            else -> throw ExtensionDataException("there is no \"${name.take(50)}\"")
        }
        ""
    } catch (e: ExtensionDataException) {
        e.message.orEmpty().ifEmpty { "it failed" }
    } catch (_: OutOfMemoryError) {
        NO_MEMORY
    }

    private fun checkPermission() {
        if (ExtensionPermission.NETWORK !in manifest.permissions) throw missingPermission(ExtensionPermission.NETWORK)
    }

    /** The manifest has told the user which servers these are. @param list is the name of [entries] in it. */
    private fun checkHost(host: String, list: String, entries: Set<String>, ticket: ExtensionBookFile?) {
        if (ExtensionHosts.allows(entries, host) { ticket?.run { read(0, size) } }) return
        val ticketToo = if (ExtensionHosts.FROM_TICKET in entries) ", and no ticket that is being fulfilled names it" else ""
        throw ExtensionDataException("the server \"$host\" is not in \"$list\" of manifest.json$ticketToo")
    }

    private fun requestOf(json: JsonObject, data: String): ExtensionRequest {
        val headers = when (val value = json["headers"]) {
            null, JsonNull -> emptyMap()
            is JsonObject -> value.mapValues { (name, _) -> value.text(name) }
            else -> throw ExtensionDataException("headers has to be an object")
        }
        return ExtensionRequest.of(json.text("url"), json.textOrNull("method") ?: "GET", headers, decodeBytes(data))
    }

    private fun fetch(id: String, response: ExtensionResponse): JsonElement {
        val limit = ExtensionRequest.MAX_BYTES
        val bytes = if ((response.length ?: 0) > limit) null else ExtensionToolkit.readUpTo(response.body, limit)
        if (bytes == null) throw ExtensionDataException("the answer has more than ${limit / 1024 / 1024} MB")
        synchronized(tasks) { tasks[id]?.bytes = bytes }
        return buildJsonObject {
            put("status", response.status)
            putJsonObject("headers") { for ((name, value) in response.headers) put(name, value) }
            put("url", response.url)
        }
    }

    private fun download(book: ExtensionBookFile, response: ExtensionResponse): JsonElement {
        // The page that a server sends with an error is no book
        val isBook = response.status in 200..299
        if (isBook && (response.length ?: 0) > MAX_BOOK_BYTES) throw ExtensionDataException("the book is bigger than ${MAX_BOOK_BYTES / 1024 / 1024} MB")
        val count = if (isBook) book.writeFrom(response.body) else 0
        // Nothing else: this can be a server that the script may not exchange data with
        return buildJsonObject {
            put("status", response.status)
            put("bytes", count)
        }
    }

    private fun launch(id: String, isNeeded: () -> Boolean, run: suspend () -> JsonElement) {
        if (!isNeeded()) throw ExtensionDataException("this is only possible while an action or a hook for books is running")
        var answer: Pair<String, JsonElement>? = null
        val job = scope.launch(start = CoroutineStart.LAZY) {
            answer = try {
                "value" to run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ExtensionDataException) {
                onFailure(e.cause ?: e)
                "error" to JsonPrimitive(e.message)
            } catch (e: Exception) {
                onFailure(e)
                "error" to JsonPrimitive("it failed: ${e.javaClass.simpleName}")
            } catch (_: OutOfMemoryError) {
                "error" to JsonPrimitive(NO_MEMORY)
            }
        }
        synchronized(tasks) {
            if (isClosed) throw ExtensionDataException(ENDED)
            if (id in tasks) throw ExtensionDataException("there already is a task with this id")
            if (tasks.size >= MAX_RUNNING) throw ExtensionDataException("there can't be more than $MAX_RUNNING requests at once")
            if (left.getAndDecrement() <= 0) throw ExtensionDataException("there are too many requests")
            tasks[id] = Task(job, isNeeded)
        }
        // This also comes when the task was cancelled before it could begin
        job.invokeOnCompletion {
            val (key, value) = answer ?: ("error" to JsonPrimitive(ENDED))
            synchronized(tasks) { if (tasks[id]?.bytes == null) tasks.remove(id) }
            deliver(buildJsonObject {
                put("task", id)
                put(key, value)
            }.toString())
        }
        job.start()
        // The call may have ended just before the task was in the list
        if (!isNeeded()) job.cancel()
    }

    /** @return what a request has brought, once. */
    fun takeBytes(id: String): ByteArray? = synchronized(tasks) { tasks[id]?.bytes?.also { tasks.remove(id) } }

    /** After a call has ended. Its tasks end with an error, which nobody may listen to any more. */
    fun endUnneeded() {
        val ended = synchronized(tasks) { tasks.filterValues { !it.isNeeded() }.onEach { tasks.remove(it.key) } }
        ended.values.forEach { it.job.cancel() }
    }

    /** Ends all tasks, and there can't be new ones. */
    fun close() {
        synchronized(tasks) {
            isClosed = true
            tasks.clear()
        }
        scope.cancel()
    }

    companion object {
        const val MAX_BOOK_BYTES = 256L * 1024 * 1024
        private const val FETCH_TIMEOUT = 120_000L

        /** For one call. */
        private const val MAX_TASKS = 100
        private const val MAX_RUNNING = 4
        private const val ENDED = "the call that this belongs to has ended"
        private const val NO_MEMORY = "there is not enough memory"
    }
}
