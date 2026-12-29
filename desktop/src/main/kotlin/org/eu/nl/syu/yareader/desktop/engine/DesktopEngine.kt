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

package org.eu.nl.syu.yareader.desktop.engine

import java.io.File
import java.io.IOException
import org.eu.nl.syu.yareader.core.AppFolders
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.engine.EngineFolders
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.engine.activeReaderEngine
import org.eu.nl.syu.yareader.engine.libraryFile
import org.eu.nl.syu.yareader.reader.ReaderEngineObjectsAccessor

/** The start of the reader engine. */
object DesktopEngine {

    /** Must stay cheap. The library is only loaded when the engine is used, on its own queue. */
    fun install(files: ProgramFiles) {
        libraryFile = files.engineLibrary
        ReaderEngines.active = activeReaderEngine
    }

    /**
     * On the engine's queue, before the first book is opened.
     *
     * The fonts of the system come last, and only those with other names than the fonts of the user and of the app.
     * Otherwise pages would break elsewhere than on Android.
     *
     * @param withSystemFonts tests go without them, because they depend on the computer
     */
    @Throws(IOException::class)
    fun setUp(files: ProgramFiles, folders: AppFolders, withSystemFonts: Boolean = true) {
        BackgroundThread.ensureBackground()
        val fonts = File(files.folder, "fonts")
        // It also finds the fonts of the user
        val engine = ReaderEngineObjectsAccessor.leaseEngineObjects().engine!!
        engine.setup(EngineFolders(folders.data, folders.cache) { File(files.folder, "pdf-fonts") }, files, listOf(fonts))
        if (withSystemFonts) engine.addSystemFonts()
        // Without any, the engine ends the whole program when it opens a book
        if (engine.getFontFaceList().isEmpty()) throw IOException("there are no fonts in $fonts")
    }
}
