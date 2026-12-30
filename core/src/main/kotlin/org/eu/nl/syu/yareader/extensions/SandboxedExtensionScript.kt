/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.add
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.eu.nl.syu.yareader.core.Cancellable
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.models.BookInfo

/**
 * Runs the script of an extension in a [ScriptRunner], which has no network, files or storage. With the permission for it, a
 * script can ask the app for a request, see [ExtensionTasks].
 *
 * The script is not trusted. It can reach [Engine.Bridge] without the functions of runtime.js, so everything that
 * matters is checked there and not in JavaScript.
 */
class SandboxedExtensionScript(
    private val manifest: ExtensionManifest,
    private val source: String,
    private val host: ExtensionHost,
    private val runners: ScriptRunner.Factory,
    private val tls: TlsHandshake
) : ExtensionScript {
    private val main = TaskQueues.main
    private val onMain = main.asDispatcher()

    @Volatile
    private var isClosed = false

    // Both are only used on the main queue
    private var engine: Engine? = null
    private var lastCallId = 0

    override suspend fun prepare() {
        withContext(onMain) { startedEngine(CallKind.ACTION.loadTimeout) }
    }

    override suspend fun runAction(actionId: String, input: ExtensionActionInput) {
        call(CallKind.ACTION, actionId) {
            buildJsonObject {
                put("place", input.place.key)
                put("text", input.text)
                put("book", input.book?.toJson() ?: JsonNull)
            }
        }
    }

    override suspend fun changeSpeech(text: String): String {
        val changed = call(CallKind.SPEECH, "") { JsonPrimitive(text) }
        if (changed.length > max(MAX_SPEECH_LENGTH, text.length)) throw ExtensionScriptException("the changed text to read aloud is too long")
        return changed
    }

    override suspend fun decrypt(encryption: String, book: ExtensionBookFile, info: BookInfo?): ExtensionDecryptAnswer {
        if (ExtensionPermission.BOOKS !in manifest.permissions) throw ExtensionScriptException("the permission \"${ExtensionPermission.BOOKS.key}\" is missing in manifest.json")
        val answer = call(CallKind.DECRYPT, "", book) {
            buildJsonObject {
                put("encryption", encryption)
                put("size", book.size)
                put("info", info?.toJson() ?: JsonNull)
            }
        }
        return ExtensionDecryptAnswer.entries.find { it.key == answer } ?: throw ExtensionScriptException("the script gave an answer that isn't known")
    }

    override suspend fun fulfill(kind: String, ticket: ExtensionBookFile): ExtensionFulfillAnswer {
        if (ExtensionPermission.NETWORK !in manifest.permissions) throw ExtensionScriptException("the permission \"${ExtensionPermission.NETWORK.key}\" is missing in manifest.json")
        val answer = call(CallKind.FULFILL, "", ticket) {
            buildJsonObject {
                put("kind", kind)
                put("size", ticket.size)
            }
        }
        return ExtensionFulfillAnswer.entries.find { it.key == answer } ?: throw ExtensionScriptException("the script gave an answer that isn't known")
    }

    override fun close() {
        isClosed = true
        val end = {
            engine?.stop(ExtensionScriptException(CLOSED))
            engine = null
        }
        if (main.isCurrent) end() else main.post(end)
    }

    private suspend fun call(kind: CallKind, name: String, book: ExtensionBookFile? = null, input: () -> JsonElement): String =
        withContext(onMain) {
            val engine = startedEngine(kind.loadTimeout)
            val id = (++lastCallId).toString()
            engine.run(id, kind, book) {
                put("id", id)
                put("kind", kind.key)
                put("name", name)
                put("input", input())
                putState()
            }
        }

    private suspend fun startedEngine(timeout: Long): Engine {
        if (isClosed) throw ExtensionScriptException(CLOSED)
        val current = engine ?: Engine().also { engine = it }
        withTimeoutOrNull(timeout) { current.loaded.await() }
            ?: throw ExtensionScriptException("the script takes too long to start")
        if (current.isStopped) throw ExtensionScriptException(CLOSED)
        return current
    }

    /** What can change between two calls. */
    private fun JsonObjectBuilder.putState() {
        val values = host.settings()
        put("language", Locale.getDefault().toLanguageTag())
        putJsonObject("settings") {
            for (setting in manifest.values) put(setting.key, values[setting.key] ?: setting.default)
        }
    }

    /** What an extension may know about a book: not where it is and not its id. */
    private fun BookInfo.toJson(): JsonObject = buildJsonObject {
        put("title", title)
        putJsonArray("authors") { authors?.forEach { add(it) } }
        put("series", series)
        put("seriesNumber", seriesNumber)
        put("language", language)
        put("description", description)
        put("progress", ((lastPosition?.percent ?: 0) / 10000.0).coerceIn(0.0, 1.0))
    }

    private enum class CallKind(val key: String, val loadTimeout: Long, val timeout: Long) {
        ACTION("action", 30_000, 30_000),
        SPEECH("speech", 5_000, 1_500),
        DECRYPT("decrypt", 30_000, 120_000),

        /** It waits for servers. */
        FULFILL("fulfill", 30_000, 300_000)
    }

    /** An action that waits for a server needs more time than others. */
    private fun timeoutOf(kind: CallKind) =
        if (kind == CallKind.ACTION && ExtensionPermission.NETWORK in manifest.permissions) NETWORK_ACTION_TIMEOUT else kind.timeout

    private class Call(val kind: CallKind, val book: ExtensionBookFile?) {
        val result = CompletableDeferred<String>()
    }

    /** How often a script may do something in one call. */
    private class Allowance(private val limit: Int) {
        private val left = AtomicInteger(limit)
        fun take(): Boolean = left.getAndDecrement() > 0
        fun refill() = left.set(limit)
    }

    /**
     * One runner with the script in it. It is thrown away if the script hangs or the runner ends.
     * Its functions are called on the main queue, except for those of [Bridge].
     */
    private inner class Engine : ScriptRunner.Listener {
        /** Done when the script has run once and calls can start. */
        val loaded = CompletableDeferred<Unit>()

        @Volatile
        var isStopped = false
            private set

        /** The running calls. [Bridge] takes out those that are done. */
        private val calls = ConcurrentHashMap<String, Call>()
        private val tasks = ExtensionTasks(
            manifest,
            Work(),
            ExtensionHttp(handshake = tls),
            onFailure = { log.warn("${manifest.id}: a request failed: ${it.toString().take(MAX_LOG_LENGTH)}") },
            deliver = ::settle
        )
        private val requests = Allowance(MAX_REQUESTS)
        private val settingChanges = Allowance(MAX_SETTING_CHANGES)
        private val storageChanges = Allowance(MAX_STORAGE_CHANGES)
        private val logLines = Allowance(MAX_LOG_LINES)
        private val dataCalls = Allowance(MAX_DATA_CALLS)
        private val unsavedStorage = AtomicReference<String?>()
        private var storageSaving: Cancellable? = null
        override val bridge: ScriptRunner.Bridge = Bridge()

        private val loadTimeout: Cancellable
        private val runner: ScriptRunner = runners.start(manifest.id, this)

        init {
            loadTimeout = main.postDelayed(LOAD_TIMEOUT) { stop(ExtensionScriptException("the script takes too long to start"), isHanging = true) }
        }

        override fun onReady() {
            if (isStopped) return
            try {
                load()
            } catch (e: Exception) {
                log.error("${manifest.id}: can't start", e)
                stop(ExtensionScriptException("the script can't be started", e))
            }
        }

        override fun onLost(reason: ExtensionScriptException, isFinal: Boolean) = stop(reason, isFinal = isFinal)

        override fun onProblem(text: String) {
            if (logLines.take()) log.warn("${manifest.id}: ${text.take(MAX_LOG_LENGTH)}")
        }

        override val isWorkingOnBook get() = calls.values.any { it.book != null }

        private fun load() {
            val config = buildJsonObject {
                put("api", EXTENSION_API_VERSION)
                put("main", manifest.main)
                putJsonArray("actions") { manifest.actions.forEach { add(it.id) } }
                put("hasSpeech", ExtensionHook.SPEECH in manifest.hooks)
                put("hasDecrypt", ExtensionHook.DECRYPT in manifest.hooks)
                put("hasFulfill", ExtensionHook.FULFILL in manifest.hooks)
                put("maxBytes", ExtensionToolkit.MAX_BYTES)
                putJsonObject("types") {
                    for (setting in manifest.values) {
                        put(
                            setting.key,
                            when (setting) {
                                is ExtensionSetting.Switch -> "boolean"
                                is ExtensionSetting.Number -> "number"
                                is ExtensionSetting.Choice, is ExtensionSetting.Text -> "string"
                            }
                        )
                    }
                }
                put("maxStorage", MAX_STORAGE)
                put("storage", host.loadStorage())
                putState()
            }
            runner.load(runtime, config.toString(), source) { error ->
                if (isStopped) return@load
                when {
                    error == null || error.length > MAX_LOG_LENGTH * 10 -> stop(ExtensionScriptException("the script can't run in this version of its engine"))
                    // It would only fail again, so later calls get the same error at once
                    error.isNotEmpty() -> stop(ExtensionScriptException(error), isFinal = true)
                    else -> {
                        loadTimeout.cancel()
                        loaded.complete(Unit)
                    }
                }
            }
        }

        suspend fun run(id: String, kind: CallKind, book: ExtensionBookFile?, message: JsonObjectBuilder.() -> Unit): String {
            val script = "__yareader('call', ${ScriptRunner.quote(buildJsonObject(message).toString())})"
            val call = Call(kind, book)
            if (kind == CallKind.ACTION) requests.refill()
            if (kind != CallKind.SPEECH) tasks.refill()
            settingChanges.refill()
            storageChanges.refill()
            logLines.refill()
            dataCalls.refill()
            calls[id] = call
            try {
                evaluate(script) { result ->
                    if (result != "true") stop(ExtensionScriptException("the script has left its page"))
                }
                val result = withTimeoutOrNull(timeoutOf(kind)) { call.result.await() }
                if (result != null) return result
                takeCall(id)
                val error = ExtensionScriptException("the script takes too long")
                when {
                    // It has most likely waited for a server, and other scripts would lose their renderer for that
                    ExtensionPermission.NETWORK in manifest.permissions -> stopIfHanging()
                    // An action may still be at work and has more time
                    !isAtWork() -> stop(error, isHanging = true)
                }
                throw error
            } catch (e: CancellationException) {
                takeCall(id)
                stopIfHanging()
                throw e
            }
        }

        /** Ends a call, and with it the tasks that were started for it. @return null if it has ended before. */
        private fun takeCall(id: String): Call? = calls.remove(id)?.also { tasks.endUnneeded() }

        /** Tells the script what has come of a task. */
        private fun settle(message: String) = main.post {
            if (!isStopped) runner.evaluate("__yareader('settle', ${ScriptRunner.quote(message)})", null)
        }

        private inner class Work : ExtensionWork {
            override fun mayUseNetwork() = calls.values.any { it.kind == CallKind.ACTION || it.kind == CallKind.FULFILL }
            override fun mayTakeLong() = isAtWork()
            override fun findTicket(id: String) = calls[id]?.takeIf { it.kind == CallKind.FULFILL }?.book
            override fun currentTicket() = calls.values.find { it.kind == CallKind.FULFILL }?.book
        }

        /** Not between calls: a script that nobody waits for has nothing to calculate. */
        private fun isInUse() = calls.isNotEmpty() || !loaded.isCompleted

        private fun isActionRunning() = calls.values.any { it.kind == CallKind.ACTION }

        /** Whether something runs that may take long. */
        private fun isAtWork() = calls.values.any { it.kind != CallKind.SPEECH }

        /** A script can't be interrupted, so one that nobody waits for any more has to show that it's not in an endless loop. */
        private fun stopIfHanging() {
            if (isStopped) return
            val giveUp = main.postDelayed(ANSWER_TIMEOUT) {
                if (!isAtWork()) stop(ExtensionScriptException("the script takes too long"), isHanging = true)
            }
            evaluate("1") { giveUp.cancel() }
        }

        private fun evaluate(script: String, onResult: (String?) -> Unit) = runner.evaluate(script) { result ->
            if (!isStopped) onResult(result)
        }

        /** @param isFinal whether the script can't be started again. */
        fun stop(reason: ExtensionScriptException, isHanging: Boolean = false, isFinal: Boolean = false) {
            if (isStopped) return
            isStopped = true
            if (engine === this && !isFinal) engine = null
            tasks.close()
            loadTimeout.cancel()
            storageSaving?.cancel()
            saveStorage()
            runner.end(isHanging)
            // This can run the code that waits, so it comes last
            loaded.completeExceptionally(reason)
            val failed = calls.values.toList()
            calls.clear()
            failed.forEach { it.result.completeExceptionally(reason) }
        }

        private fun saveStorage() {
            unsavedStorage.getAndSet(null)?.let(host::saveStorage)
        }

        /** What the script can call. Called on a thread of the runner, for one message after the other. */
        private inner class Bridge : ScriptRunner.Bridge {
            private val dataAnswers = ExtensionDataCalls(manifest, tasks::takeBytes, host::readFile)

            /** @return what is wrong, or an empty text. */
            override fun send(name: String, first: String, second: String): String = try {
                receive(name, first, second).orEmpty()
            } catch (e: Exception) {
                log.error("${manifest.id}: bad message", e)
                "it failed"
            } catch (e: StackOverflowError) {
                log.error("${manifest.id}: bad message", e)
                "it failed"
            }

            /** For all with bytes, see [ExtensionDataCalls]. */
            override fun data(name: String, options: String, data: String): String = try {
                when {
                    isStopped || runner.isLeaving -> ExtensionDataCalls.ERROR + CLOSED
                    !isInUse() -> ExtensionDataCalls.ERROR + NOT_IN_USE
                    !dataCalls.take() -> ExtensionDataCalls.ERROR + "there are too many calls"
                    // A call that has ended isn't there any more, and neither is its book
                    else -> dataAnswers.answer(name, options, data) { calls[it]?.book }
                }
            } catch (e: Exception) {
                log.error("${manifest.id}: bad message", e)
                ExtensionDataCalls.ERROR + "it failed"
            } catch (e: StackOverflowError) {
                log.error("${manifest.id}: bad message", e)
                ExtensionDataCalls.ERROR + "it failed"
            }

            /** For all that takes long, see [ExtensionTasks]. The answer comes through [settle]. @return what is wrong, or an empty text. */
            override fun start(name: String, options: String, data: String): String = try {
                when {
                    isStopped || runner.isLeaving -> CLOSED
                    !isInUse() -> NOT_IN_USE
                    !dataCalls.take() -> "there are too many calls"
                    else -> tasks.start(name, options, data)
                }
            } catch (e: Exception) {
                log.error("${manifest.id}: bad message", e)
                "it failed"
            } catch (e: StackOverflowError) {
                log.error("${manifest.id}: bad message", e)
                "it failed"
            }

            private fun receive(name: String, first: String, second: String): String? {
                if (isStopped || runner.isLeaving) return CLOSED
                if (first.length + second.length > MAX_MESSAGE_LENGTH) return "there is too much data"
                when (name) {
                    "log" -> writeLog(first, second)
                    "done" -> takeCall(first)?.let { call -> post { call.result.complete(second) } }
                    "fail" -> takeCall(first)?.let { call ->
                        post { call.result.completeExceptionally(ExtensionScriptException(second.take(MAX_LOG_LENGTH))) }
                    }
                    "setting" -> return changeSetting(first, second)
                    "storage" -> return save(first)
                    "toast", "text", "copy", "share", "link" -> return request(name, first, second)
                    else -> return "there is no \"${name.take(50)}\""
                }
                return null
            }

            private fun writeLog(level: String, text: String) {
                if (!logLines.take()) return
                val line = "${manifest.id}: ${text.take(MAX_LOG_LENGTH)}"
                when (level) {
                    "error" -> log.error(line)
                    "warn" -> log.warn(line)
                    else -> log.info(line)
                }
            }

            private fun changeSetting(key: String, value: String): String? {
                val setting = manifest.values.find { it.key == key } ?: return "there is no setting \"${key.take(50)}\""
                if (!setting.accepts(value)) return "setting \"$key\" can't have this value"
                if (!settingChanges.take()) return "there are too many changes of settings"
                post { if (!host.setSetting(key, value)) log.warn("${manifest.id}: setting \"$key\" has not been changed") }
                return null
            }

            private fun save(json: String): String? {
                if (json.length > MAX_STORAGE) return "there is too much in the storage"
                if (!storageChanges.take()) return "there are too many changes of the storage"
                val isObject = try {
                    Json.parseToJsonElement(json) is JsonObject
                } catch (_: SerializationException) {
                    false
                }
                if (!isObject) return "the storage has to be a JSON object"
                // Only the last one counts, however many a script sends
                if (unsavedStorage.getAndSet(json) == null) main.post { if (!isStopped) storageSaving = main.postDelayed(SAVE_DELAY, ::saveStorage) else saveStorage() }
                return null
            }

            private fun request(name: String, first: String, second: String): String? {
                val permission = when (name) {
                    "copy" -> ExtensionPermission.CLIPBOARD
                    "share" -> ExtensionPermission.SHARE
                    "link" -> ExtensionPermission.LINKS
                    else -> null
                }
                if (permission != null && permission !in manifest.permissions) return "the permission \"${permission.key}\" is missing in manifest.json"
                if (!isActionRunning()) return "this is only possible while an action is running"
                // Longer ones don't fit into what Android can hand to another app
                if (first.length > MAX_TEXT_LENGTH || second.length > MAX_TEXT_LENGTH) return "the text is too long"
                val link = if (name == "link") webLink(first) ?: return "this is not a link to a web page" else ""
                if (!requests.take()) return "the action does this too often"
                post {
                    when (name) {
                        "toast" -> host.showToast(first.take(MAX_TOAST_LENGTH))
                        "text" -> host.showText(first.take(MAX_TITLE_LENGTH).ifBlank { manifest.name.get() }, second)
                        "copy" -> host.copy(first)
                        "share" -> host.share(first)
                        "link" -> host.openLink(link)
                    }
                }
                return null
            }

            private fun webLink(url: String): String? {
                if (url.length > MAX_LINK_LENGTH || url.any { it <= ' ' || it == '\\' }) return null
                val (scheme, authority) = WEB_ADDRESS.find(url)?.destructured ?: return null
                val server = authority.substringAfterLast('@').replace(PORT, "")
                return if (server.isEmpty()) null else scheme.lowercase(Locale.ROOT) + url.substring(scheme.length)
            }

            /** Messages keep their order, so what a script asks for comes before the end of its call. */
            private fun post(block: () -> Unit) {
                main.post {
                    if (isStopped) return@post
                    try {
                        block()
                    } catch (e: Exception) {
                        log.error("${manifest.id}: request failed", e)
                    }
                }
            }
        }
    }

    private companion object {
        val log: SRLog = SRLog.create("extension")

        const val CLOSED = "the extension has ended"
        const val NOT_IN_USE = "this is only possible while the extension is being used"

        /** How long the runner and the script may take to start before they are given up. */
        const val LOAD_TIMEOUT = 10_000L

        const val ANSWER_TIMEOUT = 3_000L

        const val NETWORK_ACTION_TIMEOUT = 120_000L

        const val SAVE_DELAY = 1_000L

        // Lengths are in characters
        const val MAX_MESSAGE_LENGTH = 1024 * 1024
        const val MAX_STORAGE = 256 * 1024
        const val MAX_TEXT_LENGTH = 100_000

        /** Text-to-speech refuses longer ones. */
        const val MAX_SPEECH_LENGTH = 4000
        const val MAX_LINK_LENGTH = 4000
        const val MAX_TOAST_LENGTH = 500
        const val MAX_TITLE_LENGTH = 200
        const val MAX_LOG_LENGTH = 2000

        // For one call
        const val MAX_REQUESTS = 20
        const val MAX_SETTING_CHANGES = 200
        const val MAX_LOG_LINES = 500
        const val MAX_STORAGE_CHANGES = 1000

        /** Books of some kinds have many small parts, and each takes a few of these. */
        const val MAX_DATA_CALLS = 500_000

        val WEB_ADDRESS = Regex("^(https?)://([^/?#]*)", RegexOption.IGNORE_CASE)
        val PORT = Regex(":[0-9]*$")

        val runtime: String by lazy {
            checkNotNull(SandboxedExtensionScript::class.java.classLoader?.getResourceAsStream("extensions/runtime.js"))
                .use { it.reader().readText() }.trim()
        }
    }
}
