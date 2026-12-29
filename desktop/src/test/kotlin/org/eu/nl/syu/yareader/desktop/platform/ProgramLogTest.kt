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
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.eu.nl.syu.yareader.core.SRLog
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ProgramLogTest {
    @get:Rule
    val temporary = TemporaryFolder()

    @Test
    fun onlyTheLastFilesAreKept() {
        val folder = temporary.newFolder("logs")
        repeat(15) { File(folder, "log_2020-01-${10 + it}_00-00-00_000.log").writeText("old") }
        File(folder, "notes.txt").writeText("of the user")
        val log = ProgramLog(folder)
        // Turned off and on again: still one file
        repeat(2) { log.openFile()!!.use { file -> file.write("line\n".toByteArray()) } }
        val names = folder.list().orEmpty().sorted()
        assertEquals(ProgramLog.MOST_FILES + 1, names.size)
        assertEquals("notes.txt", names.last())
        assertEquals(listOf("line", "line"), File(folder, names[names.size - 2]).readLines())
    }

    @Test
    fun theOldestLinesAreForgotten() {
        val log = ProgramLog(temporary.root)
        repeat(2500) { log.keep(ProgramLog.Line(LocalTime.NOON, SRLog.INFO, "test", "$it")) }
        assertEquals("500", log.lines().first().message)
        assertEquals("2499", log.lines().last().message)
        assertEquals(2500, log.count.value)
    }
}
