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

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.core.net.toUri
import java.io.File
import javax.net.ssl.HttpsURLConnection
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PreferencesStore
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

private val log = SRLog.create("extensions")

/** The places of all versions of the app. What the user has chosen for settings is not in the backup of Android. */
internal class AndroidExtensionStore(private val context: Context) : ExtensionStore(
    File(context.filesDir, "extensions"), File(context.noBackupFilesDir, "extension_files"), PreferencesStore(context, "extensions")
) {
    override fun values(id: String): KeyValueStore = PreferencesStore(context, VALUES_FILE + id)

    override fun removeValues(id: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) context.deleteSharedPreferences(VALUES_FILE + id)
    }

    private companion object {
        const val VALUES_FILE = "extension_"
    }
}

internal class AndroidExtensionPlatform(private val context: Context) : ExtensionPlatform {
    override val runners = ScriptRunner.Factory { id, listener -> WebViewScriptRunner(context, id, listener) }

    /** Android's own verifier checks the name, unlike that of Java. */
    override val tls = VerifiedHandshake(HttpsURLConnection.getDefaultHostnameVerifier())
    override val failureTitle get() = textOf(Res.string.extension_action_failed)

    override fun describe(error: ExtensionScriptException) =
        if (error is ExtensionEngineMissingException) textOf(Res.string.extension_error_no_webview) else error.message.orEmpty()

    override fun showToast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()

    override fun copy(label: String?, text: String, isByUser: Boolean) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        // Newer versions show what was copied
        if (isByUser && Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) Toast.makeText(context, textOf(Res.string.extension_text_copied), Toast.LENGTH_SHORT).show()
    }

    override fun share(text: String) = open(
        Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), null)
    )

    override fun openLink(url: String) = open(Intent(Intent.ACTION_VIEW, url.toUri()).addCategory(Intent.CATEGORY_BROWSABLE))

    private fun open(intent: Intent) {
        try {
            context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e: ActivityNotFoundException) {
            log.error("no app for this", e)
            showToast(textOf(Res.string.extension_no_app))
        }
    }
}

/** For what has a context and no [org.eu.nl.syu.yareader.AppServices]. */
object AndroidExtensions {
    @Volatile
    private var manager: ExtensionManager? = null

    fun get(context: Context): ExtensionManager = manager ?: synchronized(this) {
        manager ?: context.applicationContext.let { ExtensionManager(AndroidExtensionStore(it), AndroidExtensionPlatform(it)) }.also { manager = it }
    }
}
