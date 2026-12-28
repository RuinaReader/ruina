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

package org.eu.nl.syu.yareader.desktop.db

import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * The SQLite that comes with the app.
 *
 * By itself it unpacks its library into the system's temporary folder at each start, and leaves it there because the
 * program ends without tidying up. So the library is unpacked here, into a folder that is emptied at each start.
 */
internal object BundledSqlite {
    private const val FOLDER_PROPERTY = "androidx.sqlite.driver.bundled.path"

    val driver by lazy { BundledSQLiteDriver() }

    /** Only the first call counts: a program loads a library once. */
    @Synchronized
    @Throws(IOException::class)
    fun unpackInto(folder: File) {
        // A package may bring the library as a file of its own
        if (System.getProperty(FOLDER_PROPERTY) != null) return
        val architecture = when (val name = System.getProperty("os.arch")) {
            "amd64", "x86_64" -> "x64"
            "aarch64" -> "arm64"
            else -> throw IOException("there is no SQLite for $name")
        }
        val name = "libsqliteJni.so"
        val library = BundledSQLiteDriver::class.java.classLoader.getResourceAsStream("natives/linux_$architecture/$name")
            ?: throw IOException("$name for $architecture is missing in the app")
        Files.createDirectories(folder.toPath())
        library.use { Files.copy(it, File(folder, name).toPath(), StandardCopyOption.REPLACE_EXISTING) }
        System.setProperty(FOLDER_PROPERTY, folder.absolutePath)
    }
}
