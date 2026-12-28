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
import java.nio.file.Files
import java.nio.file.attribute.PosixFilePermissions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class XdgFoldersTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val home get() = folder.root
    private fun folders(vararg environment: Pair<String, String>) = XdgFolders(environment.toMap(), home)

    @Test
    fun `without variables the usual folders are taken`() {
        val folders = folders()
        assertEquals(File(home, ".config/ruina"), folders.settings)
        assertEquals(File(home, ".local/share/ruina/base.db"), folders.database)
        assertEquals(File(home, ".local/share/ruina/files/encrypted-originals"), folders.encryptedOriginals)
        assertEquals(File(home, ".local/state/ruina/open"), folders.openBooks)
        assertEquals(File(home, ".cache/ruina/tmp"), folders.temporary)
        assertNull(folders.runtime)
    }

    @Test
    fun `variables count if they are absolute`() {
        val folders = folders("XDG_CONFIG_HOME" to "/c", "XDG_DATA_HOME" to "data", "XDG_STATE_HOME" to "", "HOME" to "/h", "XDG_RUNTIME_DIR" to "/run/user/1")
        assertEquals(File("/c/ruina"), folders.settings)
        assertEquals(File("/h/.local/share/ruina"), folders.data)
        assertEquals(File("/h/.local/state/ruina"), folders.state)
        assertEquals(File("/run/user/1/ruina"), folders.runtime)
    }

    @Test
    fun `folders are private, and only the temporary ones are emptied`() {
        val folders = folders()
        folders.create()
        folders.create()
        assertEquals("rwx------", PosixFilePermissions.toString(Files.getPosixFilePermissions(folders.data.toPath())))
        val book = File(folders.books, "a.epub").apply { writeText("a") }
        File(folders.temporary, "sub/sub").mkdirs()
        File(folders.temporary, "sub/file").writeText("x")
        Files.createSymbolicLink(File(folders.temporary, "sub/link").toPath(), folders.books.toPath())
        val copy = File(folders.openBooks, "copy.epub").apply { writeText("x") }
        folders.emptyTemporary()
        assertEquals(0, folders.temporary.list()!!.size)
        assertFalse(copy.exists())
        assertTrue(book.exists())
    }

    @Test
    fun `the library is suggested in the user's documents`() {
        assertEquals(File(home, "Documents/Ruina"), folders().suggestedLibrary())
        File(home, ".config").mkdirs()
        File(home, ".config/user-dirs.dirs").writeText("# XDG_DOCUMENTS_DIR=\"/no\"\nXDG_DOCUMENTS_DIR=\"\$HOME/Dokumente \\\"x\\\"\"\n")
        val documents = File(home, "Dokumente \"x\"")
        assertEquals(File(documents, "Ruina"), folders().suggestedLibrary())
        File(documents, "YAReader").mkdirs()
        assertEquals(File(documents, "YAReader"), folders().suggestedLibrary())
    }
}
