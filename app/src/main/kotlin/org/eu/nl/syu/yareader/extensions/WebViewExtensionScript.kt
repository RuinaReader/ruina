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

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.webkit.ConsoleMessage
import android.webkit.JavascriptInterface
import android.webkit.JsPromptResult
import android.webkit.JsResult
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.annotation.RequiresApi
import java.io.ByteArrayInputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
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
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.BookInfo

/**
 * Runs the script of an extension in a hidden WebView of its own, which has no network, files or storage. With the
 * permission for it, a script can ask the app for a request, see [ExtensionTasks].
 *
 * The script is not trusted. It can reach [Engine.Bridge] without the functions of runtime.js, so everything that
 * matters is checked there and not in JavaScript. There is one exception: WebRTC goes to the network whatever the
 * settings of the WebView and the policy of the page say, so runtime.js takes it out of the page before the script runs.
 * Another page would have it back, so once the script runs, the WebView loads nothing more, see [ExtensionPagePolicy], and
 * an extension whose page starts to change is stopped.
 */
internal class WebViewExtensionScript(
    context: Context,
    private val manifest: ExtensionManifest,
    private val source: String,
    private val host: ExtensionHost
) : ExtensionScript {
    private val context = context.applicationContext
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var isClosed = false

    // Both are only used on the main thread
    private var engine: Engine? = null
    private var lastCallId = 0

    override suspend fun prepare() {
        withContext(Dispatchers.Main.immediate) { startedEngine(CallKind.ACTION.loadTimeout) }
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
        val end = Runnable {
            engine?.stop(ExtensionScriptException(CLOSED))
            engine = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) end.run() else handler.post(end)
    }

    private suspend fun call(kind: CallKind, name: String, book: ExtensionBookFile? = null, input: () -> JsonElement): String =
        withContext(Dispatchers.Main.immediate) {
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
     * One WebView with the script in it. It is thrown away if the script hangs or the renderer ends.
     * Its functions are called on the main thread, except for those of [Bridge].
     */
    private inner class Engine {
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
            onFailure = { log.warn("${manifest.id}: a request failed: ${it.toString().take(MAX_LOG_LENGTH)}") },
            deliver = ::settle
        )
        private val requests = Allowance(MAX_REQUESTS)
        private val settingChanges = Allowance(MAX_SETTING_CHANGES)
        private val logLines = Allowance(MAX_LOG_LINES)
        private val dataCalls = Allowance(MAX_DATA_CALLS)
        private val unsavedStorage = AtomicReference<String?>()
        private val saveStorage = Runnable { unsavedStorage.getAndSet(null)?.let(host::saveStorage) }
        /** Read on a thread of WebView as well. */
        @Volatile
        private var isPageReady = false

        /** Set at once when the page starts to change, before [stop] can run. Read on a thread of WebView as well. */
        @Volatile
        private var hasLeftPage = false
        private val loadTimeout = Runnable { stop(ExtensionScriptException("the script takes too long to start"), isHanging = true) }
        private val view: WebView = try {
            createView()
        } catch (e: Throwable) {
            // The system throws all kinds of things if WebView is missing, disabled or being updated
            log.error("no WebView", e)
            throw ExtensionEngineMissingException(e)
        }

        init {
            engines.add(this)
            handler.postDelayed(loadTimeout, LOAD_TIMEOUT)
            // Without a base URL the page has an origin of its own, so extensions can't share anything
            view.loadDataWithBaseURL(null, PAGE, "text/html", "utf-8", null)
        }

        @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
        private fun createView() = WebView(context).apply {
            settings.apply {
                javaScriptEnabled = true
                javaScriptCanOpenWindowsAutomatically = false
                setSupportMultipleWindows(false)
                allowFileAccess = false
                allowContentAccess = false
                @Suppress("DEPRECATION")
                allowFileAccessFromFileURLs = false
                @Suppress("DEPRECATION")
                allowUniversalAccessFromFileURLs = false
                domStorageEnabled = false
                @Suppress("DEPRECATION")
                databaseEnabled = false
                setGeolocationEnabled(false)
                blockNetworkLoads = true
                cacheMode = WebSettings.LOAD_NO_CACHE
            }
            webViewClient = Client()
            webChromeClient = ChromeClient()
            addJavascriptInterface(Bridge(), "yareaderBridge")
        }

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
            val runtime = context.assets.open("extensions/runtime.js").bufferedReader().use { it.readText() }
            view.evaluateJavascript("${runtime.trim()}(${quote(config.toString())})", null)
            evaluate("__yareader('load', ${quote(source)})") { result ->
                val error = result?.takeIf { it.length <= MAX_LOG_LENGTH * 10 }?.let {
                    try {
                        (Json.parseToJsonElement(it) as? JsonPrimitive)?.contentOrNull
                    } catch (_: SerializationException) {
                        null
                    }
                }
                when {
                    error == null -> stop(ExtensionScriptException("the script can't run in this version of Android System WebView"))
                    // It would only fail again, so later calls get the same error at once
                    error.isNotEmpty() -> stop(ExtensionScriptException(error), isFinal = true)
                    else -> {
                        handler.removeCallbacks(loadTimeout)
                        loaded.complete(Unit)
                    }
                }
            }
        }

        suspend fun run(id: String, kind: CallKind, book: ExtensionBookFile?, message: JsonObjectBuilder.() -> Unit): String {
            val script = "__yareader('call', ${quote(buildJsonObject(message).toString())})"
            val call = Call(kind, book)
            if (kind == CallKind.ACTION) requests.refill()
            if (kind != CallKind.SPEECH) tasks.refill()
            settingChanges.refill()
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
        private fun settle(message: String) {
            handler.post {
                if (!isStopped) view.evaluateJavascript("__yareader('settle', ${quote(message)})", null)
            }
        }

        private inner class Work : ExtensionWork {
            override fun mayUseNetwork() = calls.values.any { it.kind == CallKind.ACTION || it.kind == CallKind.FULFILL }
            override fun mayTakeLong() = isAtWork()
            override fun findTicket(id: String) = calls[id]?.takeIf { it.kind == CallKind.FULFILL }?.book
            override fun currentTicket() = calls.values.find { it.kind == CallKind.FULFILL }?.book
        }

        private fun isActionRunning() = calls.values.any { it.kind == CallKind.ACTION }

        /** Whether something runs that may take long. */
        private fun isAtWork() = calls.values.any { it.kind != CallKind.SPEECH }

        /** A script can't be interrupted, so one that nobody waits for any more has to show that it's not in an endless loop. */
        private fun stopIfHanging() {
            if (isStopped) return
            val giveUp = Runnable {
                if (!isAtWork()) stop(ExtensionScriptException("the script takes too long"), isHanging = true)
            }
            handler.postDelayed(giveUp, ANSWER_TIMEOUT)
            evaluate("1") { handler.removeCallbacks(giveUp) }
        }

        private fun isWorkingOnBook() = calls.values.any { it.book != null }

        private fun evaluate(script: String, onResult: (String?) -> Unit) {
            view.evaluateJavascript(script) { result ->
                // The view must not be destroyed in its own callback
                handler.post { if (!isStopped) onResult(result) }
            }
        }

        /** @param isFinal whether the script can't be started again. */
        fun stop(reason: ExtensionScriptException, isHanging: Boolean = false, isFinal: Boolean = false) {
            if (isStopped) return
            isStopped = true
            if (engine === this && !isFinal) engine = null
            engines.remove(this)
            tasks.close()
            handler.removeCallbacks(loadTimeout)
            handler.removeCallbacks(saveStorage)
            saveStorage.run()
            // All WebViews of the app share the renderer and its thread. While another script works on a book, this one had
            // to wait for it and may do nothing wrong. If it does, the other one gets no further, and its time ends too.
            val endsRenderer = isHanging && engines.none { it.isWorkingOnBook() }
            // The others come back after their onRenderProcessGone
            if (endsRenderer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) view.webViewRenderProcess?.terminate()
            view.destroy()
            // Before that, the renderer only ends when nothing uses it any more
            if (endsRenderer && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) engines.toList().forEach { it.stop(ExtensionScriptLostException()) }
            // This can run the code that waits, so it comes last
            loaded.completeExceptionally(reason)
            val failed = calls.values.toList()
            calls.clear()
            failed.forEach { it.result.completeExceptionally(reason) }
        }

        /**
         * The script has tried to make the frame go somewhere else. The new page would have all that runtime.js took away,
         * so the WebView goes at once. On the main thread, in a callback of the view.
         *
         * @param isRefused whether the navigation has been refused. If not, the new page is on its way and is stopped.
         */
        private fun leavePage(url: String?, isRefused: Boolean) {
            // The page itself starts before it is ready
            if (!isPageReady || isStopped || hasLeftPage) return
            hasLeftPage = true
            log.warn("${manifest.id}: the script has tried to leave its page for ${url?.take(100)}")
            if (!isRefused) {
                try {
                    view.stopLoading()
                } catch (e: RuntimeException) {
                    log.error("${manifest.id}: can't stop loading", e)
                }
            }
            // Not here, as the view must not be destroyed in its own callback. Before anything else that waits.
            handler.postAtFrontOfQueue { stop(ExtensionScriptException(LEFT_PAGE)) }
        }

        private inner class Client : WebViewClient() {
            // Too late to keep the new page from running, as it is called after that has begun, but it ends it. Not
            // onPageCommitVisible: the view is never shown, so that may come after the page itself is ready.
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) = leavePage(url, isRefused = false)

            override fun onPageFinished(view: WebView?, url: String?) {
                if (isPageReady || isStopped) return
                isPageReady = true
                try {
                    load()
                } catch (e: Exception) {
                    log.error("${manifest.id}: can't start", e)
                    stop(ExtensionScriptException("the script can't be started", e))
                }
            }

            // Not called for every navigation in every version, and not for frames that a page makes: see shouldInterceptRequest
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                leavePage(request?.url?.toString(), isRefused = true)
                return true
            }

            @Deprecated("Used before Android 7")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                leavePage(url, isRefused = true)
                return true
            }

            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest): WebResourceResponse? {
                // The page itself can come through here as a data URL. Once the script runs, nothing can: not data:,
                // about:, blob: or javascript: either, and in no frame.
                if (!hasLeftPage && ExtensionPagePolicy.allowsRequest(request.url?.toString(), isPageReady)) return null
                return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
            }

            @RequiresApi(Build.VERSION_CODES.O)
            override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                stop(ExtensionScriptLostException())
                return true
            }
        }

        private inner class ChromeClient : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                // What the script writes comes through the bridge. This is about errors that nobody caught.
                if (logLines.take()) log.warn("${manifest.id}: ${message.message()?.take(MAX_LOG_LENGTH)} (line ${message.lineNumber()})")
                return true
            }

            /** Windows are off in the settings as well, and window.open is taken out of the page. */
            override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?) = false

            override fun onJsAlert(view: WebView?, url: String?, message: String?, result: JsResult) = result.refuse()
            override fun onJsConfirm(view: WebView?, url: String?, message: String?, result: JsResult) = result.refuse()
            override fun onJsBeforeUnload(view: WebView?, url: String?, message: String?, result: JsResult) = result.refuse()
            override fun onJsPrompt(view: WebView?, url: String?, message: String?, defaultValue: String?, result: JsPromptResult) = result.refuse()

            private fun JsResult.refuse(): Boolean {
                cancel()
                return true
            }
        }

        /** What the script can call. It runs on a thread of WebView, for one message after the other. */
        private inner class Bridge {
            private val dataAnswers = ExtensionDataCalls(manifest, tasks::takeBytes, host::readFile)

            /** @return what is wrong, or an empty text. */
            @JavascriptInterface
            fun send(name: String?, first: String?, second: String?): String = try {
                receive(name.orEmpty(), first.orEmpty(), second.orEmpty()).orEmpty()
            } catch (e: Exception) {
                log.error("${manifest.id}: bad message", e)
                "it failed"
            } catch (e: StackOverflowError) {
                log.error("${manifest.id}: bad message", e)
                "it failed"
            }

            /** For all with bytes, see [ExtensionDataCalls]. */
            @JavascriptInterface
            fun data(name: String?, options: String?, data: String?): String = try {
                when {
                    isStopped || hasLeftPage -> ExtensionDataCalls.ERROR + CLOSED
                    !dataCalls.take() -> ExtensionDataCalls.ERROR + "there are too many calls"
                    // A call that has ended isn't there any more, and neither is its book
                    else -> dataAnswers.answer(name.orEmpty(), options.orEmpty(), data.orEmpty()) { calls[it]?.book }
                }
            } catch (e: Exception) {
                log.error("${manifest.id}: bad message", e)
                ExtensionDataCalls.ERROR + "it failed"
            } catch (e: StackOverflowError) {
                log.error("${manifest.id}: bad message", e)
                ExtensionDataCalls.ERROR + "it failed"
            }

            /** For all that takes long, see [ExtensionTasks]. The answer comes through [settle]. @return what is wrong, or an empty text. */
            @JavascriptInterface
            fun start(name: String?, options: String?, data: String?): String = try {
                when {
                    isStopped || hasLeftPage -> CLOSED
                    !dataCalls.take() -> "there are too many calls"
                    else -> tasks.start(name.orEmpty(), options.orEmpty(), data.orEmpty())
                }
            } catch (e: Exception) {
                log.error("${manifest.id}: bad message", e)
                "it failed"
            } catch (e: StackOverflowError) {
                log.error("${manifest.id}: bad message", e)
                "it failed"
            }

            private fun receive(name: String, first: String, second: String): String? {
                if (isStopped || hasLeftPage) return CLOSED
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
                val isObject = try {
                    Json.parseToJsonElement(json) is JsonObject
                } catch (_: SerializationException) {
                    false
                }
                if (!isObject) return "the storage has to be a JSON object"
                // Only the last one counts, however many a script sends
                if (unsavedStorage.getAndSet(json) == null) handler.postDelayed(saveStorage, SAVE_DELAY)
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
                val uri = Uri.parse(url).normalizeScheme()
                return uri.toString().takeIf { (uri.scheme == "https" || uri.scheme == "http") && !uri.host.isNullOrEmpty() }
            }

            /** Messages keep their order, so what a script asks for comes before the end of its call. */
            private fun post(block: () -> Unit) {
                handler.post {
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

        const val LEFT_PAGE = "the script has tried to leave its page"

        /** How long the WebView and the script may take to start before they are given up. */
        const val LOAD_TIMEOUT = 10_000L

        const val ANSWER_TIMEOUT = 3_000L

        const val NETWORK_ACTION_TIMEOUT = 120_000L

        const val SAVE_DELAY = 1_000L

        /** Those that run, of all extensions. Only used on the main thread. */
        val engines = HashSet<WebViewExtensionScript.Engine>()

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

        /** Books of some kinds have many small parts, and each takes a few of these. */
        const val MAX_DATA_CALLS = 500_000

        const val PAGE = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-eval'; base-uri 'none'; form-action 'none'\">" +
            "</head><body></body></html>"

        /** A text as it is written in JavaScript. JSON allows two line ends in texts that old JavaScript doesn't. */
        fun quote(text: String): String =
            JsonPrimitive(text).toString().replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
    }
}
