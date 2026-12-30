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
import java.io.FileNotFoundException
import java.io.InputStream
import org.eu.nl.syu.yareader.core.AppResources

/**
 * What is installed with the program.
 *
 * @property folder with `fonts`, `css`, `hyph` and so on
 * @property engineLibrary the native code of the reader engine
 * @property scriptHost the program that runs the scripts of extensions. It may be missing
 */
class ProgramFiles(val folder: File, val engineLibrary: File, val scriptHost: File) : AppResources {

    override fun open(name: String): InputStream {
        val file = File(folder, name)
        if (!file.toPath().normalize().startsWith(folder.toPath().normalize())) throw FileNotFoundException(name)
        return file.inputStream()
    }

    companion object {
        /** The one who starts Java says where they are: Gradle, or the installed program. */
        fun find(): ProgramFiles {
            fun file(property: String) = File(System.getProperty(property) ?: error("Java was started without -D$property"))
            return ProgramFiles(file("ruina.resources"), file("ruina.engine"), file("ruina.scripts"))
        }
    }
}
