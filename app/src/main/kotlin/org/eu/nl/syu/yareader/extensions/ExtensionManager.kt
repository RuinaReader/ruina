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

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.SystemClock
import android.widget.Toast
import androidx.core.net.toUri
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.models.BookInfo

private val log = SRLog.create("extensions")

/** An extension on this device. */
data class InstalledExtension(
    val manifest: ExtensionManifest,
    val isEnabled: Boolean,
    /** The values of its settings, by key. There is one for every setting. */
    val values: Map<String, String>,
    /** The names of the files that the user has chosen, by the key of the setting. Those without a file are missing. */
    val files: Map<String, String> = emptyMap()
) {
    val id: String get() = manifest.id
}

/** An extension that has been read from a file and waits for the user to agree. */
class ExtensionOffer internal constructor(
    val manifest: ExtensionManifest,
    /** What is replaced by it, or null if it is new. */
    val installed: ExtensionManifest?,
    internal val files: Map<String, ByteArray>,
    /**
     * The file settings of [installed] for which the user has chosen a file that is deleted when this is installed, because
     * it can reach servers that [installed] could not. See [ExtensionUpdate].
     */
    val droppedFiles: List<ExtensionSetting.File> = emptyList()
)

/** The user has chosen a file that is bigger than the extension wants it. */
class ExtensionFileTooBigException(val maxBytes: Int) : IOException("the file has more than $maxBytes bytes")

/** What came of asking extensions to decrypt a book. */
sealed class ExtensionDecryptResult {
    /** No extension handled this scheme. */
    object NotHandled : ExtensionDecryptResult()

    /** The output now holds the decrypted book. */
    data class Success(val extensionId: String) : ExtensionDecryptResult()

    /** @property reason is "missingKey", "wrongKey", "damaged", "unsupported", or a message for the author of the extension. */
    data class Failed(val extensionId: String, val reason: String) : ExtensionDecryptResult()
}

/** What came of asking extensions for the book that a ticket is for. */
sealed class ExtensionFulfillResult {
    /** No extension handled this kind of ticket. */
    object NotHandled : ExtensionFulfillResult()

    /**
     * The output now holds the book.
     *
     * @property suggestedName what its file could be called. It is only a name, without folders, and can be used as it is.
     */
    data class Success(val extensionId: String, val suggestedName: String?) : ExtensionFulfillResult()

    /**
     * @property reason is "missingKey", "wrongKey", "damaged", "unsupported", "expired", "network", or a message for the
     *   author of the extension.
     */
    data class Failed(val extensionId: String, val reason: String) : ExtensionFulfillResult()
}

/** A text that an extension shows. */
data class ExtensionMessage(val extensionName: String, val title: String, val text: String)

/** The extensions of the app: what is installed, what is set, and the way to run them. */
class ExtensionManager private constructor(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val store = ExtensionStore(context)

    /** Held while folders change, and while a script is looked up: it must be of the version that is installed. */
    private val changes = Mutex()
    private val running = HashMap<String, RunningScript>()

    /** Held while a book is decrypted. All scripts share one thread, so two books at once would only take each other's time. */
    private val decrypting = Mutex()

    /** Held while a ticket is made into a book. It waits for servers, and books that are decrypted don't wait for that. */
    private val fulfilling = Mutex()

    /** How often each extension has failed in a row to change a sentence. */
    private val speechFailures = ConcurrentHashMap<String, Int>()

    @Volatile
    private var speechChange: Job? = null

    private val _extensions = MutableStateFlow<List<InstalledExtension>?>(null)

    /** All installed extensions, by name. It is null until they have been read. */
    val extensions: StateFlow<List<InstalledExtension>?> = _extensions.asStateFlow()

    private val _message = MutableStateFlow<ExtensionMessage?>(null)

    /** What an extension wants to show now. */
    val message: StateFlow<ExtensionMessage?> = _message.asStateFlow()

    private class RunningScript(val script: ExtensionScript) {
        var calls = 0
        var end: Job? = null
    }

    init {
        scope.launch {
            changes.withLock { _extensions.value = withContext(Dispatchers.IO) { store.loadAll() }.sorted() }
        }
    }

    /** @throws ExtensionFormatException if the file isn't an extension. @throws java.io.IOException if it can't be read. */
    suspend fun read(uri: Uri): ExtensionOffer {
        val installed = extensions.first { it != null }.orEmpty()
        return withContext(Dispatchers.IO) { store.readOffer(uri) { id -> installed.find { it.id == id } } }
    }

    /**
     * Installs an extension. If it replaces an older version, its settings are kept, and it stays off if that was off. The
     * files chosen in its settings are kept too, unless the new version can reach servers that the old one could not.
     * @throws java.io.IOException
     */
    suspend fun install(offer: ExtensionOffer) = change(offer.manifest.id) { id ->
        val extension = withContext(Dispatchers.IO) {
            store.install(offer)
            store.load(offer.manifest)
        }
        _extensions.update { list -> (list.orEmpty().filter { it.id != id } + extension).sorted() }
    }

    /** Removes an extension with its settings and all it has stored. */
    suspend fun remove(id: String) = change(id) {
        withContext(Dispatchers.IO) { store.remove(id) }
        _extensions.update { list -> list?.filter { it.id != id } }
    }

    /** Not a part of the screen that asked: an extension that is half changed would stay so when the user leaves. */
    private suspend fun change(id: String, block: suspend (String) -> Unit) {
        scope.async {
            changes.withLock {
                stop(id)
                block(id)
                speechFailures.remove(id)
            }
        }.await()
    }

    fun setEnabled(id: String, isEnabled: Boolean) {
        store.setEnabled(id, isEnabled)
        speechFailures.remove(id)
        update(id) { it.copy(isEnabled = isEnabled) }
        if (!isEnabled) scope.launch { stop(id) }
    }

    fun setValue(id: String, key: String, value: String) {
        trySetValue(id, key, value)
    }

    private fun trySetValue(id: String, key: String, value: String): Boolean {
        val setting = find(id)?.manifest?.values?.find { it.key == key }
        if (setting == null || !setting.accepts(value)) return false
        store.setValue(id, key, value)
        update(id) { it.copy(values = it.values + (key to value)) }
        return true
    }

    /**
     * Keeps a copy of a file as the value of a setting.
     *
     * @throws ExtensionFileTooBigException if it has more than the setting allows.
     * @throws java.io.IOException if it can't be read or saved.
     */
    suspend fun setFile(id: String, key: String, uri: Uri) {
        val setting = findFile(id, key) ?: return
        val (name, data) = withContext(Dispatchers.IO) { store.readChosenFile(uri, setting.maxBytes) }
        changeFiles {
            // It may have been removed or replaced while the file was read
            if (data.size <= (findFile(id, key)?.maxBytes ?: -1)) {
                withContext(Dispatchers.IO) { store.saveFile(id, key, name, data) }
                update(id) { it.copy(files = it.files + (key to name)) }
            }
        }
    }

    /** Deletes the copy of the file. @throws java.io.IOException if it is still there. */
    suspend fun clearFile(id: String, key: String) = changeFiles {
        if (findFile(id, key) != null) {
            withContext(Dispatchers.IO) { store.removeFile(id, key) }
            update(id) { it.copy(files = it.files - key) }
        }
    }

    /** As in [change], but scripts go on: they read a file anew each time. */
    private suspend fun changeFiles(block: suspend () -> Unit) = scope.async { changes.withLock { block() } }.await()

    private fun findFile(id: String, key: String) = find(id)?.manifest?.files?.find { it.key == key }

    /** Sets all values to their defaults, and deletes the files that were chosen. */
    fun resetValues(id: String) {
        store.resetValues(id)
        update(id) { extension -> extension.copy(values = extension.manifest.values.associate { it.key to it.default }) }
        for (file in find(id)?.manifest?.files.orEmpty()) {
            scope.launch {
                try {
                    clearFile(id, file.key)
                } catch (e: IOException) {
                    log.error("$id: can't delete a file", e)
                }
            }
        }
    }

    /** Starts an action. If it fails, the user is told. */
    fun runAction(extensionId: String, actionId: String, input: ExtensionActionInput) {
        val name = find(extensionId)?.manifest?.name?.get() ?: return
        scope.launch {
            try {
                withScript(extensionId) { it.runAction(actionId, input) }
            } catch (e: ExtensionScriptException) {
                log.error("$extensionId: action $actionId failed", e)
                Toast.makeText(context, texts().getString(R.string.extension_action_failed, name, messageOf(e)), Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun messageOf(e: ExtensionScriptException) =
        if (e is ExtensionEngineMissingException) texts().getString(R.string.extension_error_no_webview) else e.message

    /** The language of the app can differ from that of the device, which the context has. */
    private fun texts(): Context =
        context.createConfigurationContext(Configuration(context.resources.configuration).apply { setLocale(Locale.getDefault()) })

    /** Gets the scripts ready that change what is read aloud, so that the first sentence doesn't wait for them. */
    fun prepareSpeech() {
        speechFailures.clear()
        scope.launch {
            extensions.first { it != null }
            for (extension in speechExtensions()) {
                try {
                    withScript(extension.id) { it.prepare() }
                } catch (e: ExtensionScriptException) {
                    log.error("${extension.id}: can't be prepared", e)
                }
            }
        }
    }

    /**
     * Lets extensions change a sentence before it is read aloud. If they take too long, it stays as it is.
     * It blocks the thread, which can't be the main thread: the scripts run there.
     */
    fun changeSpeechBlocking(text: String): String {
        if (text.isBlank() || speechExtensions().isEmpty()) return text
        // Only the wait ends with the time, as the main thread may be busy with waiting for this one
        val changed = AtomicReference(text)
        val change = scope.launch(Dispatchers.Default) { changeSpeech(changed) }
        speechChange = change
        runBlocking { withTimeoutOrNull(SPEECH_TIMEOUT_MS) { change.join() } }
        change.cancel()
        // With what was done in time
        return changed.get()
    }

    /** Ends a wait in [changeSpeechBlocking] at once. */
    fun cancelSpeechChange() {
        speechChange?.cancel()
    }

    private suspend fun changeSpeech(sentence: AtomicReference<String>) {
        for (extension in speechExtensions()) {
            val start = SystemClock.elapsedRealtime()
            try {
                val changed = withScript(extension.id) { it.changeSpeech(sentence.get()) }
                currentCoroutineContext().ensureActive()
                if (!changed.isNullOrBlank()) sentence.set(changed)
                speechFailures.remove(extension.id)
            } catch (e: CancellationException) {
                if (SystemClock.elapsedRealtime() - start >= SLOW_SPEECH_MS) countSpeechFailure(extension.id)
                throw e
            } catch (e: ExtensionScriptException) {
                log.error("${extension.id}: speech failed", e)
                if (e !is ExtensionScriptLostException) countSpeechFailure(extension.id)
            }
        }
    }

    private fun countSpeechFailure(id: String) {
        speechFailures[id] = (speechFailures[id] ?: 0) + 1
    }

    /** Without those that keep failing: each of them would hold up every sentence. */
    private fun speechExtensions() = extensions.value.orEmpty().filter {
        it.isEnabled && ExtensionHook.SPEECH in it.manifest.hooks && (speechFailures[it.id] ?: 0) < MAX_SPEECH_FAILURES
    }

    /**
     * Which encryption schemes the enabled extensions say they can remove. Empty if none can.
     * Like [canDecryptBooks], it is about the current value of [extensions], so it changes with that.
     */
    fun decryptableSchemes(): Set<String> = decryptExtensions().flatMapTo(LinkedHashSet()) { it.manifest.decrypts }

    /** Whether any enabled extension has the decrypt hook. */
    fun canDecryptBooks(): Boolean = decryptExtensions().isNotEmpty()

    private fun decryptExtensions() = extensions.value.orEmpty().filter { it.isEnabled && ExtensionHook.DECRYPT in it.manifest.hooks }

    /**
     * Asks each enabled extension that removes this kind of encryption, in turn, to write a decrypted copy of [input] into [output].
     * Stops at the first success. [output] is deleted unless one succeeds. Books wait for each other.
     *
     * @param encryption the app's BookEncryption name, lowerCamelCase.
     * @return the first failure if no extension succeeds.
     */
    suspend fun decryptBook(encryption: String, input: File, output: File, book: BookInfo?): ExtensionDecryptResult {
        // Before anything is deleted
        require(input.canonicalPath != output.canonicalPath) { "a book can't be decrypted into itself" }
        return decrypting.withLock {
            extensions.first { it != null }
            val candidates = decryptExtensions().filter { encryption in it.manifest.decrypts }
            val outcome = writeWithFirst(candidates, output) { id ->
                writeWith(id, ExtensionBookFile.MAX_INPUT_BYTES, { ExtensionBookFile(input, output) }) { script, file ->
                    script.decrypt(encryption, file, book).key
                }
            }
            when {
                outcome == null -> ExtensionDecryptResult.NotHandled
                outcome.problem == null -> ExtensionDecryptResult.Success(outcome.extensionId)
                else -> ExtensionDecryptResult.Failed(outcome.extensionId, outcome.problem)
            }
        }
    }

    /**
     * Which kinds of tickets the enabled extensions say they can turn into books. Empty if none can.
     * Like [canFulfill], it is about the current value of [extensions], so it changes with that.
     */
    fun fulfillableKinds(): Set<String> = fulfillExtensions().flatMapTo(LinkedHashSet()) { it.manifest.fulfills }

    /** Whether any enabled extension has the fulfill hook. */
    fun canFulfill(): Boolean = fulfillExtensions().isNotEmpty()

    private fun fulfillExtensions() = extensions.value.orEmpty().filter { it.isEnabled && ExtensionHook.FULFILL in it.manifest.hooks }

    /**
     * Asks each enabled extension that takes this kind of ticket, in turn, to get the book that the ticket [input] is for and to
     * write it into [output]. Stops at the first success. [output] is deleted unless one succeeds. Tickets wait for each
     * other. One can take minutes, as it waits for servers.
     *
     * @param kind such as "acsm".
     * @return the first failure if no extension succeeds.
     */
    suspend fun fulfillBook(kind: String, input: File, output: File): ExtensionFulfillResult {
        // Before anything is deleted
        require(input.canonicalPath != output.canonicalPath) { "a ticket can't be replaced by its book" }
        return fulfilling.withLock {
            extensions.first { it != null }
            val candidates = fulfillExtensions().filter { kind in it.manifest.fulfills }
            val outcome = writeWithFirst(candidates, output) { id ->
                writeWith(id, MAX_TICKET_BYTES, { ExtensionBookFile(input, output, ExtensionTasks.MAX_BOOK_BYTES) }) { script, file ->
                    script.fulfill(kind, file).key
                }
            }
            when {
                outcome == null -> ExtensionFulfillResult.NotHandled
                outcome.problem == null -> ExtensionFulfillResult.Success(outcome.extensionId, outcome.suggestedName)
                else -> ExtensionFulfillResult.Failed(outcome.extensionId, outcome.problem)
            }
        }
    }

    /** What an extension that didn't say no has made of a book. @property problem is null if the book is there. */
    private class WriteOutcome(val extensionId: String, val problem: String?, val suggestedName: String? = null)

    /** @return the first success, or else the first failure, or null if the book is for none of them. */
    private suspend fun writeWithFirst(candidates: List<InstalledExtension>, output: File, write: suspend (id: String) -> WriteOutcome?): WriteOutcome? {
        var isDone = false
        try {
            var failure: WriteOutcome? = null
            for (extension in candidates) {
                val outcome = write(extension.id) ?: continue
                if (outcome.problem == null) {
                    isDone = true
                    return outcome
                }
                if (failure == null) failure = outcome
            }
            return failure
        } finally {
            if (!isDone) withContext(NonCancellable + Dispatchers.IO) { output.delete() }
        }
    }

    /** @param run gives the key of the answer. "done" and "notHandled" mean the same in all of them. */
    private suspend fun writeWith(
        id: String,
        maxInputBytes: Long,
        open: () -> ExtensionBookFile,
        run: suspend (ExtensionScript, ExtensionBookFile) -> String
    ): WriteOutcome? {
        var file: ExtensionBookFile? = null
        try {
            withContext(Dispatchers.IO) {
                file = open()
            }
            val book = file!!
            if (book.size > maxInputBytes) return WriteOutcome(id, "the file is bigger than ${maxInputBytes / 1024 / 1024} MB")
            return when (val answer = withScript(id) { run(it, book) }) {
                null, ExtensionDecryptAnswer.NOT_HANDLED.key -> null
                ExtensionDecryptAnswer.DONE.key -> {
                    withContext(NonCancellable + Dispatchers.IO) { book.finish() }
                    WriteOutcome(id, null, book.suggestedName)
                }
                else -> WriteOutcome(id, answer)
            }
        } catch (e: ExtensionScriptException) {
            log.error("$id: can't write a book", e)
            return WriteOutcome(id, messageOf(e).orEmpty())
        } catch (e: IOException) {
            log.error("$id: can't write a book", e)
            return WriteOutcome(id, e.message.orEmpty())
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { file?.close() }
        }
    }

    fun dismissMessage() {
        _message.value = null
    }

    /** @return null if the extension is gone or turned off. */
    private suspend fun <T> withScript(id: String, block: suspend (ExtensionScript) -> T): T? = withContext(Dispatchers.Main.immediate) {
        val current = changes.withLock {
            val extension = find(id)?.takeIf { it.isEnabled } ?: return@withContext null
            running[id] ?: run {
                val source = try {
                    withContext(Dispatchers.IO) { store.readScript(extension.manifest) }
                } catch (e: IOException) {
                    throw ExtensionScriptException("its script can't be read", e)
                } ?: return@withContext null
                // It may have been turned off while its script was read
                if (find(id)?.isEnabled != true) return@withContext null
                RunningScript(WebViewExtensionScript(context, extension.manifest, source, Host(id))).also { running[id] = it }
            }
        }
        current.end?.cancel()
        current.calls++
        try {
            block(current.script)
        } finally {
            current.calls--
            if (current.calls == 0) {
                current.end = scope.launch {
                    delay(IDLE_MS)
                    if (running[id] === current) stop(id)
                }
            }
        }
    }

    /** On the main thread, as all that touches [running]. */
    private fun stop(id: String) {
        running.remove(id)?.let {
            it.end?.cancel()
            it.script.close()
        }
    }

    private fun find(id: String) = extensions.value?.find { it.id == id }

    private fun update(id: String, change: (InstalledExtension) -> InstalledExtension) =
        _extensions.update { list -> list?.map { if (it.id == id) change(it) else it } }

    private fun List<InstalledExtension>.sorted() = sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.manifest.name.get() })

    private inner class Host(private val id: String) : ExtensionHost {
        override fun settings() = find(id)?.values.orEmpty()

        override fun setSetting(key: String, value: String) = trySetValue(id, key, value)

        override fun loadStorage() = store.loadStorage(id)

        override fun saveStorage(json: String) {
            // Not after it has been removed
            if (find(id) != null) store.saveStorage(id, json)
        }

        override fun readFile(key: String) = findFile(id, key)?.let { store.readFile(id, it) }

        override fun showToast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

        override fun showText(title: String, text: String) {
            val name = find(id)?.manifest?.name?.get() ?: return
            _message.value = ExtensionMessage(name, title, text)
        }

        override fun copy(text: String) {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText(find(id)?.manifest?.name?.get(), text))
        }

        override fun share(text: String) = open(
            Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
        )

        override fun openLink(url: String) = open(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))

        private fun open(intent: Intent) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (e: ActivityNotFoundException) {
                log.error("$id: no app for this", e)
                Toast.makeText(context, texts().getString(R.string.extension_no_app), Toast.LENGTH_LONG).show()
            }
        }
    }

    companion object {
        /** A ticket is only a page of text. */
        private const val MAX_TICKET_BYTES = 1024 * 1024L
        private const val IDLE_MS = 2 * 60 * 1000L
        private const val SPEECH_TIMEOUT_MS = 2000L
        private const val MAX_SPEECH_FAILURES = 3

        /** An extension that is stopped after this time was too slow itself, and not only behind a slow one. */
        private const val SLOW_SPEECH_MS = 1500L

        @Volatile
        private var instance: ExtensionManager? = null

        fun get(context: Context): ExtensionManager = instance ?: synchronized(this) {
            instance ?: ExtensionManager(context.applicationContext).also { instance = it }
        }
    }
}
