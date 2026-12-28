/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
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

import java.io.OutputStream
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.SettingsManager

object ProgramLogging {
    private val log = SRLog.create("proglog")
    private val lock = Any()
    @Volatile
    private var currentEngineLevelValue = SettingsManager.LoggingLevel.VERBOSE

    /** Makes a new file for the log. Null if there is no place for one. Set by the platform. */
    @Volatile
    var openLogFile: (SRProperties) -> OutputStream? = { null }

    /** Is told whether the log is written to a file now. */
    @Volatile
    var onFileLogging: (Boolean) -> Unit = {}

    fun syncFromProperties(properties: SRProperties) {
        val level = SettingsManager.LoggingLevel.fromCode(
            properties.getProperty(PropNames.App.LOGGING_LEVEL)
        ) ?: SettingsManager.LoggingLevel.VERBOSE
        currentEngineLevelValue = level
        SRLog.setMinimumPriority(level.priority)
        applyEngineLevel(level)

        if (isFileLoggingEnabled(properties)) startFileLogging(properties) else stopFileLogging()
    }

    fun applyEngineLevel(level: SettingsManager.LoggingLevel) {
        currentEngineLevelValue = level
        synchronized(lock) {
            runCatching {
                ReaderEngineObjectsAccessor.peekEngineObjects()?.engine?.setLogLevel(level.engineLevel)
            }.onFailure {
                log.warn("Unable to apply engine log level", it)
            }
        }
    }

    fun currentEngineLevel(): SettingsManager.LoggingLevel {
        return currentEngineLevelValue
    }

    fun startFileLogging(properties: SRProperties): Boolean {
        val output = openLogFile(properties) ?: return false

        SRLog.setFileSink(output)
        onFileLogging(true)
        return true
    }

    fun stopFileLogging() {
        SRLog.setFileSink(null)
        onFileLogging(false)
    }

    private fun isFileLoggingEnabled(properties: SRProperties): Boolean {
        return properties.getBool(
            PropNames.App.LOGGING_FILE_ENABLED,
            properties.getBool(PropNames.App.LOGGING_ALWAYS, false)
        )
    }
}
