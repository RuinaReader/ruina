/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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
import java.io.ByteArrayOutputStream
import kotlin.math.max

object CoverImageUtils {
    /**
     * @return a JPEG that is not bigger than a full screen preview needs, or null if this is not an image
     */
    fun shrink(data: ByteArray): ByteArray? {
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        val longestSide = max(options.outWidth, options.outHeight)
        if (longestSide <= 0)
            return null
        options.inJustDecodeBounds = false
        options.inSampleSize = CoverSize.sampleSize(longestSide)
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
        opaque.compress(Bitmap.CompressFormat.JPEG, CoverSize.JPEG_QUALITY, output)
        opaque.recycle()
        return output.toByteArray()
    }
}
