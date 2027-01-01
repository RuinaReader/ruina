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

package org.eu.nl.syu.yareader

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

/** Lends pictures to other apps, from the folder of [AndroidSharing]. */
class SharedFiles : FileProvider(R.xml.shared_files)

class AndroidSharing(private val context: Context, private val tell: (String) -> Unit) : Sharing {
    override val canSend get() = true

    override fun sendText(text: String) = send(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text))

    override fun sendPicture(png: ByteArray) {
        val picture = lend(png) ?: return tell(textOf(Res.string.image_save_failed))
        val intent = Intent(Intent.ACTION_SEND).setType(PNG).putExtra(Intent.EXTRA_STREAM, picture).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        // For the small picture where the user chooses an app
        intent.clipData = ClipData.newUri(context.contentResolver, null, picture)
        send(intent)
    }

    override fun copyText(text: String) = copy(ClipData.newPlainText(null, text), textOf(Res.string.quote_copied))

    override fun copyPicture(png: ByteArray) {
        val picture = lend(png) ?: return tell(textOf(Res.string.quote_copy_failed))
        copy(ClipData.newUri(context.contentResolver, textOf(Res.string.quote_share), picture), textOf(Res.string.quote_picture_copied))
    }

    private fun copy(clip: ClipData, message: String) {
        (context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(clip)
        // Newer versions show what was copied
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.S_V2) tell(message)
    }

    private fun send(intent: Intent) = try {
        context.startActivity(Intent.createChooser(intent, null).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (e: ActivityNotFoundException) {
        log.error("nobody takes this", e)
        tell(textOf(Res.string.extension_no_app))
    }

    /** The last few stay: another app may not have read them yet. */
    private fun lend(png: ByteArray): Uri? = try {
        val folder = File(context.cacheDir, FOLDER).apply { mkdirs() }
        folder.listFiles().orEmpty().sortedByDescending { it.lastModified() }.drop(KEPT).forEach { it.delete() }
        val file = File(folder, "quote-${System.currentTimeMillis()}.png").apply { writeBytes(png) }
        FileProvider.getUriForFile(context, "${context.packageName}.shared", file)
    } catch (e: IOException) {
        log.error("cannot write the picture", e)
        null
    }

    private companion object {
        val log = SRLog.create("sharing")
        const val PNG = "image/png"

        /** As in `shared_files.xml`. */
        const val FOLDER = "shared"
        const val KEPT = 4
    }
}
