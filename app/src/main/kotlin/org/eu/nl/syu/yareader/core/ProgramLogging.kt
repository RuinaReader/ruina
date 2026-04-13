/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
 * Modified by YAReader Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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
import androidx.documentfile.provider.DocumentFile
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.ui.components.AppStatusBarCoordinator
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager

object ProgramLogging {
    private val log = SRLog.create("proglog")
    private val lock = Any()
    @Volatile
    private var currentEngineLevelValue = SettingsManager.LoggingLevel.VERBOSE

    fun syncFromProperties(context: Context, properties: SRProperties) {
        val level = SettingsManager.LoggingLevel.fromCode(
            properties.getProperty(PropNames.App.LOGGING_LEVEL)
        ) ?: SettingsManager.LoggingLevel.VERBOSE
        currentEngineLevelValue = level
        SRLog.setMinimumPriority(level.androidPriority)
        applyEngineLevel(level)

        if (isFileLoggingEnabled(properties)) startFileLogging(context, properties) else stopFileLogging()
    }

    fun applyEngineLevel(level: SettingsManager.LoggingLevel) {
        currentEngineLevelValue = level
        synchronized(lock) {
            runCatching {
                ReaderEngineObjectsAccessor.peekEngineObjects()?.crEngineNGBinding?.setLogLevel(level.engineLevel)
            }.onFailure {
                log.warn("Unable to apply engine log level", it)
            }
        }
    }

    fun currentEngineLevel(): SettingsManager.LoggingLevel {
        return currentEngineLevelValue
    }

    fun startFileLogging(context: Context, properties: SRProperties): Boolean {
        val syncDirUriString = properties.getProperty(PropNames.App.SYNC_DIR, "")
        if (syncDirUriString.isEmpty()) return false

        val syncDirUri = runCatching { Uri.parse(syncDirUriString) }.getOrNull() ?: return false
        val root = DocumentFile.fromTreeUri(context, syncDirUri) ?: return false
        if (!root.isDirectory) return false

        val logsDir = root.findFile("logs") ?: root.createDirectory("logs") ?: return false
        if (!logsDir.isDirectory) {
            return false
        }
        val timestamp = SimpleDateFormat("yyyy-MM-dd_HH-mm-ss_SSS", Locale.US).format(Date())
        val logFile = logsDir.createFile("text/plain", "log_$timestamp.log") ?: return false
        val output = context.contentResolver.openOutputStream(logFile.uri) ?: return false

        SRLog.setFileSink(output)
        AppStatusBarCoordinator.setLogging(true)
        return true
    }

    fun stopFileLogging() {
        SRLog.setFileSink(null)
        AppStatusBarCoordinator.setLogging(false)
    }

    private fun isFileLoggingEnabled(properties: SRProperties): Boolean {
        return properties.getBool(
            PropNames.App.LOGGING_FILE_ENABLED,
            properties.getBool(PropNames.App.LOGGING_ALWAYS, false)
        )
    }
}
