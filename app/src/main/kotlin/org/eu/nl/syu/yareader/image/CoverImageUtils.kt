/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.image

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import org.eu.nl.syu.yareader.core.SRLog
import java.io.ByteArrayOutputStream
import kotlin.math.max

object CoverImageUtils {
    private val log = SRLog.create("coverutl")

    /** Covers up to this size are stored as they are. */
    private const val MAX_UNCHANGED_SIZE = 512 * 1024

    /** Enough for a full screen preview, pixels. */
    private const val MAX_DIMENSION = 2000
    private const val JPEG_QUALITY = 88

    /**
     * Make a cover small enough for the database.
     *
     * Android cannot read a database row bigger than 2 MB: such a cover could be written, but never
     * read, so it was extracted from the book file again each time it was needed.
     *
     * @return the same data if it is small, a smaller JPEG otherwise, or the same data if it is not an image
     */
    fun limitSize(data: ByteArray): ByteArray {
        if (data.size <= MAX_UNCHANGED_SIZE)
            return data
        return try {
            shrink(data)?.takeIf { it.size < data.size } ?: data
        } catch (e: Exception) {
            log.error("cannot shrink a cover of ${data.size} bytes", e)
            data
        } catch (e: OutOfMemoryError) {
            log.error("not enough memory to shrink a cover of ${data.size} bytes")
            data
        }
    }

    private fun shrink(data: ByteArray): ByteArray? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        val longestSide = max(options.outWidth, options.outHeight)
        if (longestSide <= 0)
            return null
        options.inJustDecodeBounds = false
        options.inSampleSize = sampleSize(longestSide)
        val source = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: return null
        // JPEG has no transparency: it would become black
        val opaque = if (source.hasAlpha()) {
            Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888).also {
                Canvas(it).apply {
                    drawColor(Color.WHITE)
                    drawBitmap(source, 0f, 0f, null)
                }
                source.recycle()
            }
        } else {
            source
        }
        val output = ByteArrayOutputStream()
        opaque.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
        opaque.recycle()
        return output.toByteArray()
    }

    /**
     * @return power of two that brings the longest side close to, but not far below, MAX_DIMENSION
     */
    internal fun sampleSize(longestSide: Int): Int {
        var size = 1
        while (longestSide / (size * 2) >= MAX_DIMENSION * 3 / 4)
            size *= 2
        return size
    }
}
