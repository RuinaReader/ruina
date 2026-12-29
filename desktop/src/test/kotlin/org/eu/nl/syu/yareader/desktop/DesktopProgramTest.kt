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

package org.eu.nl.syu.yareader.desktop

import java.io.File
import kotlinx.coroutines.runBlocking
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.LogOutput
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.desktop.engine.DesktopEngine
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.XdgFolders
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Starts the program as a user does, in folders of its own. */
class DesktopProgramTest {
    @get:Rule
    val home = TemporaryFolder()

    /** Prints the names of the fonts, waits for a line and ends. */
    object Fonts {
        @JvmStatic
        fun main(arguments: Array<String>) {
            SRLog.output = LogOutput { _, _, _ -> }
            val folders = XdgFolders(mapOf("HOME" to arguments[0]))
            val program = DesktopProgram.start(ProgramFiles.find(), folders, ThreadTaskQueue("main queue"))
            if (program == null) {
                println("runs already")
                return
            }
            val fonts = runBlocking {
                BackgroundThread.await {
                    DesktopEngine.setUp(program.files, folders)
                    ReaderEngineObjectsAccessor.peekEngineObjects()!!.engine!!.getFontFaceList().toList()
                }
            }
            println(fonts.joinToString("|"))
            readln()
            program.end(3)
        }
    }

    private fun start() = OtherProgram(Fonts, home.root.path)

    @Test
    fun startsOnceWithTheFontsOfTheSystem() {
        assumeTrue("build the engine first: tools/engine-build/build-desktop.sh", ProgramFiles.find().engineLibrary.exists())
        start().use { first ->
            val fonts = first.readLine()!!.split("|")
            assertTrue("$fonts", fonts.containsAll(listOf("Literata", "EB Garamond")))
            assertEquals("no name twice", fonts.distinct(), fonts)
            // What Fontconfig finds here can only be compared with what it says itself
            val expected = ProcessBuilder("fc-list", ":scalable=true", "family").start().inputReader().readLines().filter { it.isNotBlank() }
            if (expected.any { "Literata" !in it && "Garamond" !in it }) assertTrue("$fonts", fonts.size > 2)

            start().use { second ->
                assertEquals("runs already", second.readLine())
                assertEquals(0, second.waitForStatus())
            }
            first.process.outputWriter().apply { write("end\n"); flush() }
            assertEquals(3, first.waitForStatus())
        }
        // The folders are free again
        start().use { assertTrue(it.readLine()!!.contains("Literata")) }
        assertTrue(File(home.root, ".cache/ruina/engineCache").isDirectory)
    }
}
