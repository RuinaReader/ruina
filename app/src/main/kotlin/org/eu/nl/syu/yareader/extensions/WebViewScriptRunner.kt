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

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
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
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import org.eu.nl.syu.yareader.core.SRLog

/**
 * A hidden WebView with the script of one extension, which has no network, files or storage.
 *
 * WebRTC goes to the network whatever the settings of the WebView and the policy of the page say, so runtime.js takes it out of
 * the page before the script runs. Another page would have it back, so once the script runs, the WebView loads nothing more, see
 * [ExtensionPagePolicy], and an extension whose page starts to change is stopped.
 */
internal class WebViewScriptRunner(
    private val context: Context,
    private val extensionId: String,
    private val listener: ScriptRunner.Listener
) : ScriptRunner {
    private val handler = Handler(Looper.getMainLooper())

    /** Read on a thread of WebView as well. */
    @Volatile
    private var isPageReady = false

    /** Set at once when the page starts to change, before the script can be stopped. Read on a thread of WebView as well. */
    @Volatile
    override var isLeaving = false
        private set
    private var isEnded = false

    private val view: WebView = try {
        createView()
    } catch (e: Throwable) {
        // The system throws all kinds of things if WebView is missing, disabled or being updated
        log.error("no WebView", e)
        throw ExtensionEngineMissingException(e)
    }

    init {
        runners.add(this)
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

    override fun load(runtime: String, config: String, script: String, onResult: (String?) -> Unit) {
        view.evaluateJavascript("$runtime(${ScriptRunner.quote(config)})", null)
        evaluate("__yareader('load', ${ScriptRunner.quote(script)})") { result ->
            onResult(result?.takeIf { it.length <= MAX_ERROR_LENGTH }?.let {
                try {
                    (Json.parseToJsonElement(it) as? JsonPrimitive)?.contentOrNull
                } catch (_: SerializationException) {
                    null
                }
            })
        }
    }

    override fun evaluate(code: String, onResult: ((String?) -> Unit)?) = view.evaluateJavascript(code, onResult?.let {
        // The view must not be destroyed in its own callback
        { result -> handler.post { if (!isEnded) it(result) } }
    })

    override fun end(isHanging: Boolean) {
        isEnded = true
        runners.remove(this)
        // All WebViews of the app share the renderer and its thread. While another script works on a book, this one had
        // to wait for it and may do nothing wrong. If it does, the other one gets no further, and its time ends too.
        val endsRenderer = isHanging && runners.none { it.listener.isWorkingOnBook }
        // The others come back after their onRenderProcessGone
        if (endsRenderer && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) view.webViewRenderProcess?.terminate()
        view.destroy()
        // Before that, the renderer only ends when nothing uses it any more
        if (endsRenderer && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) runners.toList().forEach { it.listener.onLost(ExtensionScriptLostException()) }
    }

    /**
     * The script has tried to make the frame go somewhere else. The new page would have all that runtime.js took away,
     * so the WebView goes at once. On the main thread, in a callback of the view.
     *
     * @param isRefused whether the navigation has been refused. If not, the new page is on its way and is stopped.
     */
    private fun leavePage(url: String?, isRefused: Boolean) {
        // The page itself starts before it is ready
        if (!isPageReady || isEnded || isLeaving) return
        isLeaving = true
        log.warn("$extensionId: the script has tried to leave its page for ${url?.take(100)}")
        if (!isRefused) {
            try {
                view.stopLoading()
            } catch (e: RuntimeException) {
                log.error("$extensionId: can't stop loading", e)
            }
        }
        // Not here, as the view must not be destroyed in its own callback. Before anything else that waits.
        handler.postAtFrontOfQueue { if (!isEnded) listener.onLost(ExtensionScriptException(LEFT_PAGE)) }
    }

    private inner class Client : WebViewClient() {
        // Too late to keep the new page from running, as it is called after that has begun, but it ends it. Not
        // onPageCommitVisible: the view is never shown, so that may come after the page itself is ready.
        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) = leavePage(url, isRefused = false)

        override fun onPageFinished(view: WebView?, url: String?) {
            if (isPageReady || isEnded) return
            isPageReady = true
            listener.onReady()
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
            if (!isLeaving && ExtensionPagePolicy.allowsRequest(request.url?.toString(), isPageReady)) return null
            return WebResourceResponse("text/plain", "utf-8", 403, "Forbidden", emptyMap(), ByteArrayInputStream(ByteArray(0)))
        }

        @RequiresApi(Build.VERSION_CODES.O)
        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            listener.onLost(ExtensionScriptLostException())
            return true
        }
    }

    private inner class ChromeClient : WebChromeClient() {
        override fun onConsoleMessage(message: ConsoleMessage): Boolean {
            // What the script writes comes through the bridge. This is about errors that nobody caught.
            listener.onProblem("${message.message()} (line ${message.lineNumber()})")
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
        @JavascriptInterface
        fun send(name: String?, first: String?, second: String?): String = listener.bridge.send(name.orEmpty(), first.orEmpty(), second.orEmpty())

        @JavascriptInterface
        fun data(name: String?, options: String?, data: String?): String = listener.bridge.data(name.orEmpty(), options.orEmpty(), data.orEmpty())

        @JavascriptInterface
        fun start(name: String?, options: String?, data: String?): String = listener.bridge.start(name.orEmpty(), options.orEmpty(), data.orEmpty())
    }

    private companion object {
        val log: SRLog = SRLog.create("extension")

        const val LEFT_PAGE = "the script has tried to leave its page"

        /** In characters, as JSON */
        const val MAX_ERROR_LENGTH = 20_000

        /** Those that run, of all extensions. Only used on the main thread. */
        val runners = HashSet<WebViewScriptRunner>()

        const val PAGE = "<!DOCTYPE html><html><head><meta charset=\"utf-8\">" +
            "<meta http-equiv=\"Content-Security-Policy\" content=\"default-src 'none'; script-src 'unsafe-eval'; base-uri 'none'; form-action 'none'\">" +
            "</head><body></body></html>"
    }
}
