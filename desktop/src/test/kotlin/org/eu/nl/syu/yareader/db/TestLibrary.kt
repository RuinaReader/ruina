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

package org.eu.nl.syu.yareader.db

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.random.Random
import org.eu.nl.syu.yareader.desktop.db.openTestDatabase
import org.eu.nl.syu.yareader.desktop.engine.DesktopEngine
import org.eu.nl.syu.yareader.desktop.library.DesktopLibraryPlatform
import org.eu.nl.syu.yareader.desktop.platform.ProgramFiles
import org.eu.nl.syu.yareader.desktop.platform.emptyFolder

/** A database in a folder of its own. */
object TestLibrary {
    private val folder: File = Files.createTempDirectory("ruina-library-test").toFile()

    init {
        Runtime.getRuntime().addShutdownHook(Thread { emptyFolder(folder); folder.delete() })
        // Books without a rendering mode get the usual one of the engine
        DesktopEngine.install(ProgramFiles.find())
    }

    val platform: LibraryPlatform = DesktopLibraryPlatform

    fun open(schema: SqlSchema = LibrarySchema): SqlDatabase = openTestDatabase(File(folder, "base.db"), schema)

    fun delete() {
        File(folder, "base.db").delete()
    }

    /** A PNG that is much bigger than the same picture as a JPEG. */
    fun picture(width: Int, height: Int): ByteArray {
        val random = Random(1)
        val image = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until height) for (x in 0 until width) image.setRGB(x, y, 0x404040 + (random.nextInt() and 0x070707))
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }
}
