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

package org.eu.nl.syu.yareader.backup

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.viewmodel.BackupFiles

/** @param syncDir the address of the folder that the user has chosen, empty if there is none */
class AndroidBackupFiles(private val app: Context, private val syncDir: () -> String) : BackupFiles {

    /** In the folder of the user, if there is one. The folder of the app is deleted together with the app. */
    override val defaultDestination: String
        get() = syncDir().ifEmpty { null }?.let { "${folderName(it)}/${BackupFileNames.BACKUP_DIR_NAME}" } ?: defaultBackupFile(app).absolutePath

    override fun nameOf(address: String) = DocumentFile.fromSingleUri(app, address.toUri())?.name ?: address

    override fun write(contents: BackupContents, destination: String?, options: ReadingInfoExportOptions): String? {
        val copy = writeToSyncFolder(contents, options)
        return when {
            destination != null -> nameOf(destination).takeIf { contents.writeTo(app, destination.toUri(), options) }
            copy != null -> copy
            else -> defaultBackupFile(app, options.compressionEnabled).let { own -> own.absolutePath.takeIf { contents.writeTo(own, options) } }
        }
    }

    private fun writeToSyncFolder(contents: BackupContents, options: ReadingInfoExportOptions): String? {
        val compressed = options.compressionEnabled
        val syncDir = syncDir().ifEmpty { return null }
        return try {
            val root = DocumentFile.fromTreeUri(app, syncDir.toUri())
            val folder = root?.findFile(BackupFileNames.BACKUP_DIR_NAME) ?: root?.createDirectory(BackupFileNames.BACKUP_DIR_NAME)
            val file = folder?.createFile(if (compressed) "application/gzip" else "application/json", BackupFileNames.fileName(false, compressed))
            if (file == null || !contents.writeTo(app, file.uri, options)) return null
            "$defaultDestination/${file.name}"
        } catch (e: Exception) {
            log.error("can't export to the sync folder", e)
            null
        }
    }

    override fun open(address: String): InputStream? = app.contentResolver.openInputStream(address.toUri())

    override fun say(text: String, isLong: Boolean) = Toast.makeText(app, text, if (isLong) Toast.LENGTH_LONG else Toast.LENGTH_SHORT).show()

    private companion object {
        val log = SRLog.create("backup")
    }
}

/** What the user called the folder: the address of it says more than anybody wants to know. */
internal fun folderName(address: String): String =
    Uri.decode(Uri.parse(address).lastPathSegment ?: address).substringAfter(':').trim('/').ifEmpty { Uri.decode(address) }
