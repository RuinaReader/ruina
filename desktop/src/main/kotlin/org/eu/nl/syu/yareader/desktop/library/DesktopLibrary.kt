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

package org.eu.nl.syu.yareader.desktop.library

import java.awt.Color
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.concurrent.CountDownLatch
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueue
import org.eu.nl.syu.yareader.db.DBWrapper
import org.eu.nl.syu.yareader.db.LibraryAccess
import org.eu.nl.syu.yareader.db.LibraryDatabase
import org.eu.nl.syu.yareader.db.LibraryPlatform
import org.eu.nl.syu.yareader.db.LibrarySchema
import org.eu.nl.syu.yareader.desktop.db.DesktopDatabase
import org.eu.nl.syu.yareader.image.CoverSize
import org.eu.nl.syu.yareader.models.BookAddress

/**
 * The library's database of this program.
 *
 * @param file it may come from a phone
 * @param libraryFolder see [DesktopDatabase.open]
 */
class DesktopLibrary(private val queue: TaskQueue, file: File, libraryFolder: File) : LibraryAccess {

    val database = LibraryDatabase(queue) {
        val books = DBWrapper(DesktopDatabase.open(file, LibrarySchema, libraryFolder), DesktopLibraryPlatform)
        val count = books.markBooksOfOtherDevices(::isOnlyOnPhone)
        if (count > 0) log.info("$count books have their file on another device")
        books
    }

    override fun withLibrary(action: (LibraryDatabase) -> Unit) = action(database)

    /** Returns when everything that was asked for is written. */
    fun close() {
        val isClosed = CountDownLatch(1)
        database.close()
        queue.post { isClosed.countDown() }
        isClosed.await()
    }

    internal companion object {
        private val log = SRLog.create("library")

        /** Where phones have their files. */
        private val PHONE_FOLDERS = listOf("/storage/", "/sdcard/", "/data/", "/mnt/sdcard/")

        /**
         * A file that is somewhere else here, such as on a disk that isn't connected now, is no matter of this: looking
         * for the books of the library finds out about it.
         */
        fun isOnlyOnPhone(address: String): Boolean = when (val place = BookAddress.parse(address).place) {
            is BookAddress.Place.FromOutside -> true
            is BookAddress.Place.OnDevice -> PHONE_FOLDERS.any { place.path.startsWith(it) } && !File(place.path).exists()
            else -> false
        }
    }
}

internal object DesktopLibraryPlatform : LibraryPlatform {

    // JPEG, PNG, GIF and BMP. A big cover of another kind is left out by the database
    override fun shrinkCover(data: ByteArray): ByteArray? {
        val picture = ImageIO.createImageInputStream(ByteArrayInputStream(data)).use { input ->
            val reader = ImageIO.getImageReaders(input).asSequence().firstOrNull() ?: return null
            try {
                reader.input = input
                val step = CoverSize.sampleSize(maxOf(reader.getWidth(0), reader.getHeight(0)))
                reader.read(0, reader.defaultReadParam.apply { setSourceSubsampling(step, step, 0, 0) })
            } finally {
                reader.dispose()
            }
        }
        // JPEG has no transparency: it would become black
        val opaque = BufferedImage(picture.width, picture.height, BufferedImage.TYPE_INT_RGB)
        opaque.createGraphics().apply { drawImage(picture, 0, 0, Color.WHITE, null) }.dispose()
        val output = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpeg").next()
        try {
            ImageIO.createImageOutputStream(output).use {
                writer.output = it
                val options = writer.defaultWriteParam.apply {
                    compressionMode = ImageWriteParam.MODE_EXPLICIT
                    compressionQuality = CoverSize.JPEG_QUALITY / 100f
                }
                writer.write(null, IIOImage(opaque, null, null), options)
            }
        } finally {
            writer.dispose()
        }
        return output.toByteArray()
    }

    override fun textOfHtml(html: String): String = HtmlText.of(html)
}
