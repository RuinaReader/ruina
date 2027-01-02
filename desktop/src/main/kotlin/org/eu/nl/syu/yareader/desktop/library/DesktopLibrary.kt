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

import java.io.File
import java.util.concurrent.CountDownLatch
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
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.Canvas
import org.jetbrains.skia.Color
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint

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

    // With Skia, which gives the memory back at once. A big cover needs up to 100 MB, and Java would keep that for long
    override fun shrinkCover(data: ByteArray): ByteArray? {
        val picture = try {
            Image.makeFromEncoded(data)
        } catch (_: IllegalArgumentException) {
            return null
        }
        return picture.use {
            val step = CoverSize.sampleSize(maxOf(picture.width, picture.height))
            Bitmap().use { small ->
                small.allocPixels(ImageInfo.makeN32Premul(maxOf(1, picture.width / step), maxOf(1, picture.height / step)))
                val isDrawn = small.peekPixels()?.use { picture.scalePixels(it, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), false) }
                if (isDrawn != true) return null
                // JPEG has no transparency: it would become black
                Canvas(small).use { canvas ->
                    Paint().use { white ->
                        white.color = Color.WHITE
                        white.blendMode = BlendMode.DST_OVER
                        canvas.drawPaint(white)
                    }
                }
                small.setImmutable()
                Image.makeFromBitmap(small).use { it.encodeToData(EncodedImageFormat.JPEG, CoverSize.JPEG_QUALITY)?.use { jpeg -> jpeg.bytes } }
            }
        }
    }

    override fun textOfHtml(html: String): String = HtmlText.of(html)
}
