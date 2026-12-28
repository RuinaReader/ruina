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
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption
import java.nio.file.Path
import java.nio.file.attribute.PosixFilePermissions
import org.eu.nl.syu.yareader.core.AppFolders

/** The app's folders where Linux programs have them, see the XDG Base Directory Specification. */
class XdgFolders(
    private val environment: Map<String, String> = System.getenv(),
    userHome: File = File(System.getProperty("user.home"))
) : AppFolders {

    // The specification: a path that isn't absolute must be ignored
    private fun folder(variable: String): File? = environment[variable]?.let(::File)?.takeIf { it.isAbsolute }

    private val home = folder("HOME") ?: userHome

    override val settings = File(folder("XDG_CONFIG_HOME") ?: File(home, ".config"), NAME)
    override val data = File(folder("XDG_DATA_HOME") ?: File(home, ".local/share"), NAME)
    override val state = File(folder("XDG_STATE_HOME") ?: File(home, ".local/state"), NAME)
    override val cache = File(folder("XDG_CACHE_HOME") ?: File(home, ".cache"), NAME)

    override val database = File(data, "base.db")
    override val books = File(data, "files")
    override val openBooks = File(state, "open")
    override val temporary = File(cache, "tmp")

    /** For sockets. The system empties it when the user logs out. Null if there is none. */
    val runtime: File? = folder("XDG_RUNTIME_DIR")?.let { File(it, NAME) }

    /** Only the user may look into them. */
    @Throws(IOException::class)
    fun create() = listOf(settings, data, books, state, openBooks, cache, temporary).forEach(::createPrivateFolder)

    /**
     * Removes what an earlier run has left behind, because the program ends without tidying up. Another instance may
     * still use it, so [SingleInstance] comes first.
     */
    fun emptyTemporary() {
        emptyFolder(temporary)
        emptyFolder(openBooks)
    }

    /** To be offered at the first start: the folder of the app's old name if there is one, otherwise a new one. */
    fun suggestedLibrary(): File {
        val documents = documents()
        return File(documents, "YAReader").takeIf { it.isDirectory } ?: File(documents, "Ruina")
    }

    /** From the file in which desktops keep the names of the user's folders, in the user's language. */
    private fun documents(): File {
        val file = File(settings.parentFile, "user-dirs.dirs")
        val line = try {
            file.readLines().lastOrNull { it.trim().startsWith("XDG_DOCUMENTS_DIR=") }
        } catch (_: IOException) {
            null
        }
        val value = line?.substringAfter('=')?.trim()?.removeSurrounding("\"")?.replace(Regex("""\\(.)"""), "$1")
        return when {
            value == null -> null
            value.startsWith("\$HOME/") -> File(home, value.removePrefix("\$HOME/"))
            else -> File(value).takeIf { it.isAbsolute }
        } ?: File(home, "Documents")
    }

    private companion object {
        const val NAME = "ruina"
    }
}

private val ONLY_OWNER = PosixFilePermissions.fromString("rwx------")

internal fun hasPosixPermissions(path: Path) = "posix" in path.fileSystem.supportedFileAttributeViews()

/** Leaves the permissions of a folder that is already there as they are: the user may have changed them on purpose. */
@Throws(IOException::class)
internal fun createPrivateFolder(folder: File) {
    val path = folder.toPath()
    if (Files.isDirectory(path)) return
    if (hasPosixPermissions(path)) Files.createDirectories(path, PosixFilePermissions.asFileAttribute(ONLY_OWNER))
    else Files.createDirectories(path)
}

/** Deletes everything in it, but follows no links out of it. What can't be deleted stays. */
internal fun emptyFolder(folder: File) {
    folder.listFiles()?.forEach { file ->
        if (Files.isDirectory(file.toPath(), LinkOption.NOFOLLOW_LINKS)) emptyFolder(file)
        file.delete()
    }
}
