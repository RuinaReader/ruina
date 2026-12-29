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
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** The whole program with a library, from the command line. Each command is a start of its own. */
class LibraryCommandTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val shared get() = File(temporary.root, "shared")

    object Program {
        @JvmStatic
        fun main(arguments: Array<String>) = org.eu.nl.syu.yareader.desktop.main(arguments)
    }

    private inner class Computer(name: String) {
        private val home = File(temporary.root, name).apply { mkdirs() }

        fun run(vararg arguments: String, status: Int = 0): List<String> {
            // The folders come from the environment, as they do for a user
            val variables = listOf("XDG_CONFIG_HOME", "XDG_DATA_HOME", "XDG_STATE_HOME", "XDG_CACHE_HOME", "XDG_RUNTIME_DIR").associateWith { File(home, it).path }
            return OtherProgram(Program, LibraryCommand.NAME, *arguments, environment = variables + ("HOME" to home.path)).use { program ->
                val output = program.readAll()
                assertEquals("${arguments.toList()}: $output", status, program.waitForStatus())
                output
            }
        }

        fun titles() = run("list").map { it.split("\t")[1] }.toSet()
    }

    private fun write(folder: File, title: String) = File(folder.apply { mkdirs() }, "$title.fb2").apply {
        writeText("""<?xml version="1.0" encoding="utf-8"?><FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0"><description>
            <title-info><author><last-name>Writer</last-name></author><book-title>$title</book-title><lang>en</lang></title-info></description>
            <body><section><p>$title</p></section></body></FictionBook>""")
    }

    @Before
    fun findEngine() = assumeTrue("build the engine first: tools/engine-build/build-desktop.sh", ProgramFiles.find().engineLibrary.exists())

    @Test
    fun aLibraryFromTheCommandLine() {
        val one = Computer("one")
        val two = Computer("two")
        val outside = write(File(temporary.root, "outside"), "Copied")
        write(File(shared, "files"), "Found")
        write(File(shared, "files"), "Other")

        one.run("folder", shared.path)
        one.run("import")
        one.run("import", outside.path)
        assertEquals(setOf("Found", "Other", "Copied"), one.titles())
        assertEquals(1, one.run("find", "copi").size)
        assertEquals(3, one.run("find", "writer").size)

        assertEquals(emptyList<String>(), one.run("sync"))
        two.run("folder", shared.path)
        two.run("import")
        assertEquals("the copied one was moved to the shared folder", setOf("Found", "Other", "Copied"), two.titles())
        assertEquals(1, two.run("sync").count { it.startsWith("device\t") })

        val id = one.run("find", "found").single().substringBefore("\t")
        one.run("delete", id)
        assertFalse(File(shared, "files/Found.fb2").exists())
        one.run("sync")
        two.run("import")
        two.run("sync")
        assertEquals(setOf("Other", "Copied"), two.titles())
        assertTrue(outside.exists())

        one.run("delete", "999", status = 1)
        one.run("import", "/no/such/file.fb2")
        one.run("nonsense", status = 2)
        one.run("restore", outside.path, status = 1)
    }
}
