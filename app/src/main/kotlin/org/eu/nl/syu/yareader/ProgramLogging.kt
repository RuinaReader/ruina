/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by Aleksey Chernov <valexlin@gmail.com>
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

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object ProgramLogging {
    private val log = SRLog.create("proglog")
    private val lock = Any()
    private var writer: LogcatWriter? = null
    private var startedAt: Long = 0L

    fun syncFromProperties(context: Context, properties: SRProperties) {
        val level = SettingsManager.LoggingLevel.fromCode(
            properties.getProperty(PropNames.App.LOGGING_LEVEL)
        ) ?: SettingsManager.LoggingLevel.VERBOSE
        SRLog.setMinimumPriority(level.androidPriority)
        applyEngineLevel(level)

        if (isFileLoggingEnabled(properties)) startFileLogging(context, properties) else stopFileLogging()
    }

    fun applyEngineLevel(level: SettingsManager.LoggingLevel) {
        synchronized(lock) {
            runCatching {
                val engineObjects = ReaderEngineObjectsAccessor.leaseEngineObjects()
                try {
                    engineObjects.crEngineNGBinding?.setLogLevel(level.engineLevel)
                } finally {
                    ReaderEngineObjectsAccessor.releaseEngineObject(engineObjects)
                }
            }.onFailure {
                log.warn("Unable to apply engine log level", it)
            }
        }
    }

    fun startFileLogging(context: Context, properties: SRProperties): Boolean {
        synchronized(lock) {
            if (writer != null) return true
        }

        val syncDirUriString = properties.getProperty(PropNames.App.SYNC_DIR, "")
        if (syncDirUriString.isEmpty()) return false

        val syncDirUri = runCatching { Uri.parse(syncDirUriString) }.getOrNull() ?: return false
        val root = DocumentFile.fromTreeUri(context, syncDirUri) ?: return false
        if (!root.isDirectory) return false

        val logsDir = root.findFile("logs") ?: root.createDirectory("logs") ?: return false
        val now = Date()
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss_SSS", Locale.US).format(now)
        val logFile = logsDir.createFile("text/plain", "log_$timestamp.log") ?: return false
        val output = context.contentResolver.openOutputStream(logFile.uri) ?: return false

        val started = LogcatWriter()
        if (!started.start(now, output)) {
            runCatching { output.close() }
            return false
        }

        synchronized(lock) {
            writer = started
            startedAt = now.time
        }
        AppStatusBarCoordinator.setLogging(true)
        return true
    }

    fun stopFileLogging() {
        synchronized(lock) {
            writer?.stop()
            writer = null
            startedAt = 0L
        }
        AppStatusBarCoordinator.setLogging(false)
    }

    private fun isFileLoggingEnabled(properties: SRProperties): Boolean {
        return properties.getBool(
            PropNames.App.LOGGING_FILE_ENABLED,
            properties.getBool(PropNames.App.LOGGING_ALWAYS, false)
        )
    }
}
