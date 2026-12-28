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

package org.eu.nl.syu.yareader.core

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.documentfile.provider.DocumentFile
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.ui.components.AppStatusBarCoordinator

/** The Android side of [SRLog] and [ProgramLogging]: the system's log, and a file in the folder `logs` of the library folder. */
object AndroidLogging {

    fun install(context: Context) {
        val appContext = context.applicationContext
        SRLog.output = LogOutput { priority, tag, message -> Log.println(priority, tag, message) }
        ProgramLogging.openLogFile = { openLogFile(appContext, it) }
        ProgramLogging.onFileLogging = { AppStatusBarCoordinator.setLogging(it) }
    }

    private fun openLogFile(context: Context, properties: SRProperties): OutputStream? {
        val syncDirUriString = properties.getProperty(PropNames.App.SYNC_DIR, "")
        if (syncDirUriString.isEmpty()) return null

        val syncDirUri = runCatching { Uri.parse(syncDirUriString) }.getOrNull() ?: return null
        val root = DocumentFile.fromTreeUri(context, syncDirUri) ?: return null
        if (!root.isDirectory) return null

        val logsDir = root.findFile("logs") ?: root.createDirectory("logs") ?: return null
        if (!logsDir.isDirectory) return null
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss_SSS", Locale.US).format(Date())
        val logFile = logsDir.createFile("text/plain", "log_$timestamp.log") ?: return null
        return context.contentResolver.openOutputStream(logFile.uri)
    }
}
