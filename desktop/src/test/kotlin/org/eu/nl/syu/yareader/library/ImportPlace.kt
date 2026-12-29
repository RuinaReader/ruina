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

package org.eu.nl.syu.yareader.library

import java.io.File
import java.nio.file.Files
import org.eu.nl.syu.yareader.extensions.BookExtensions
import org.eu.nl.syu.yareader.desktop.DesktopServices
import org.eu.nl.syu.yareader.desktop.library.DesktopLibrary
import org.eu.nl.syu.yareader.desktop.platform.JsonFileStore
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue
import org.eu.nl.syu.yareader.desktop.platform.emptyFolder
import org.eu.nl.syu.yareader.engine.TestEngine
import org.eu.nl.syu.yareader.reader.PageBackgrounds

/** Where the import of a test finds and puts everything: a folder with books, the database, the program's own copies. */
class ImportPlace {
    init {
        TestEngine.engine
    }

    private val home = Files.createTempDirectory("ruina-import-test").toFile()
    private val ownFolder = File(home, "own")

    val folder = TestFolder(File(home, "library"))
    val settings = JsonFileStore.open(File(home, "settings.json"))
    val sources = DecryptedSources(JsonFileStore.open(File(home, "sources.json")))
    val temporary = File(home, "temporary")
    val database = DesktopLibrary(ThreadTaskQueue("db"), File(home, "base.db"), File(home, "sqlite"))
    val decryption = BookDecryption(BookExtensions.None, settings, sources, temporary)
    val storage = BookStorage(ownFolder, library = { PlainFolder(folder.root) })

    fun services(suggestions: JsonFileStore): DesktopServices {
        val files = ProgramFiles.find()
        return DesktopServices(
            settings, storage, database, decryption, { folder.root }, files, PageBackgrounds(File(home, "backgrounds"), files), suggestions
        )
    }

    /** All files in the program's own folder, also unfinished ones. */
    fun ownFiles(): List<File> = ownFolder.walk().filter { it.isFile }.toList()

    fun close() {
        database.close()
        folder.allow()
        emptyFolder(home)
        home.delete()
    }

    /** The library folder of a test. */
    class TestFolder(val root: File) {
        val tree: String get() = root.path

        init {
            root.mkdirs()
        }

        fun allow() {
            root.setReadable(true)
        }

        fun forbid() {
            root.setReadable(false)
        }

        /** Nothing is left in it, as in the place of a drive that isn't mounted. */
        fun empty() = emptyFolder(root)

        fun write(path: String, bytes: ByteArray, replace: Boolean = false) {
            val file = File(root, path)
            check(replace || !file.exists())
            file.parentFile.mkdirs()
            file.writeBytes(bytes)
        }

        fun delete(path: String) = check(File(root, path).delete())
        fun address(path: String): String = File(root, path).path
    }
}
