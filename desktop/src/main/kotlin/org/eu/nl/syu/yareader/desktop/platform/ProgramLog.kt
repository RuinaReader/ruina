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

package org.eu.nl.syu.yareader.desktop.platform

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eu.nl.syu.yareader.core.LogOutput
import org.eu.nl.syu.yareader.core.ProgramLogging
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SRProperties

/** The Linux side of [SRLog] and [ProgramLogging]: what was logged lately can be looked at, and goes to files if the user wants that. */
class ProgramLog(val folder: File) {
    class Line(val time: LocalTime, val priority: Int, val tag: String, val message: String) {
        override fun toString() = "${TIME.format(time)} $tag: $message"
    }

    private val kept = ArrayDeque<Line>()
    private val changes = MutableStateFlow(0L)

    /** Another number after each line. */
    val count = changes.asStateFlow()

    /** The oldest first. */
    fun lines(): List<Line> = synchronized(kept) { kept.toList() }

    // One for each run, however often the user turns it off and on
    private val file = File(folder, "log_${FILE.format(LocalDateTime.now())}.log")

    fun install() {
        val before = SRLog.output
        SRLog.output = LogOutput { priority, tag, message ->
            before.write(priority, tag, message)
            keep(Line(LocalTime.now(), priority, tag, message))
        }
        ProgramLogging.openLogFile = { openFile() }
    }

    internal fun keep(line: Line) {
        synchronized(kept) {
            if (kept.size == MOST_LINES) kept.removeFirst()
            kept.addLast(line)
            changes.value++
        }
    }

    /** Uses what the settings say about the log. */
    fun apply(settings: KeyValueStore) {
        val properties = SRProperties()
        for (name in SETTINGS) settings.getString(name)?.let { properties.setProperty(name, it) }
        ProgramLogging.syncFromProperties(properties)
    }

    internal fun openFile(): OutputStream? = try {
        createPrivateFolder(folder)
        // The names begin with the time
        val old = folder.listFiles { it: File -> it.name.startsWith("log_") && it.name.endsWith(".log") && it != file }.orEmpty().sortedBy { it.name }
        old.dropLast(MOST_FILES - 1).forEach { it.delete() }
        FileOutputStream(file, true)
    } catch (e: IOException) {
        SRLog.create("program").error("no log can be written to '$folder'", e)
        null
    }

    companion object {
        private const val MOST_LINES = 2000
        const val MOST_FILES = 10
        private val TIME = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
        private val FILE = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss_SSS")
        val SETTINGS = listOf(PropNames.App.LOGGING_LEVEL, PropNames.App.LOGGING_FILE_ENABLED, PropNames.App.LOGGING_ALWAYS)
    }
}
