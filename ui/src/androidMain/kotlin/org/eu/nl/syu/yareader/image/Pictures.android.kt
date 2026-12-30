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

package org.eu.nl.syu.yareader.image

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Paint
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import androidx.core.net.toUri
import java.io.ByteArrayOutputStream
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget

actual fun imageOf(pixels: IntArray, width: Int, height: Int): ImageBitmap =
    Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888).asImageBitmap()

actual fun decodePicture(data: ByteArray, width: Int): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, options)
    if (options.outWidth <= 0) return null
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (options.outWidth / (options.inSampleSize * 2) >= width) options.inSampleSize *= 2
    return try {
        val picture = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: return null
        val scaled = Bitmap.createScaledBitmap(picture, width, (width * picture.height / picture.width).coerceAtLeast(1), true)
        if (scaled !== picture) picture.recycle()
        scaled.asImageBitmap()
    } catch (_: OutOfMemoryError) {
        null
    }
}

actual fun decodeLargePicture(data: ByteArray, side: Int): ImageBitmap? {
    val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(data, 0, data.size, options)
    options.inJustDecodeBounds = false
    options.inSampleSize = 1
    while (minOf(options.outWidth, options.outHeight) / (options.inSampleSize * 2) >= side) options.inSampleSize *= 2
    return BitmapFactory.decodeByteArray(data, 0, data.size, options)?.asImageBitmap()
}

actual fun ImageBitmap.encodePng(): ByteArray? = ByteArrayOutputStream().use { output ->
    // Quality means nothing for PNG
    if (asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 0, output)) output.toByteArray() else null
}

actual fun ImageBitmap.encodeJpeg(quality: Int): ByteArray? = ByteArrayOutputStream().use { output ->
    if (asAndroidBitmap().compress(Bitmap.CompressFormat.JPEG, quality, output)) output.toByteArray() else null
}

actual fun loadPicture(address: String): ImageBitmap? =
    PictureLoader.load((AppServices.current as HasContext).context, address.toUri())?.asImageBitmap()

/** What the services of Android have for this module. */
interface HasContext {
    val context: Context
}

actual val coverAllocator: PixelAllocator = BitmapAllocator(Bitmap.Config.RGB_565)

actual val pictureAllocator: PixelAllocator = BitmapAllocator()

actual fun PixelTarget.toImageBitmap(): ImageBitmap = bitmap.asImageBitmap()

actual fun ImageBitmap.finish(): ImageBitmap {
    val drawn = asAndroidBitmap()
    return drawn.copy(Bitmap.Config.ARGB_8888, false).also { drawn.recycle() }.asImageBitmap()
}

actual fun ImageBitmap.release() = asAndroidBitmap().recycle()

private val smooth = Paint(Paint.FILTER_BITMAP_FLAG)

actual fun DrawScope.drawBent(picture: ImageBitmap, columns: Int, corners: FloatArray) =
    drawContext.canvas.nativeCanvas.drawBitmapMesh(picture.asAndroidBitmap(), columns, 1, corners, 0, null, 0, smooth)

internal actual fun Canvas.drawMesh(picture: ImageBitmap, columns: Int, rows: Int, places: FloatArray, shades: IntArray, paint: androidx.compose.ui.graphics.Paint) =
    nativeCanvas.drawBitmapMesh(picture.asAndroidBitmap(), columns, rows, places, 0, shades, 0, paint.asFrameworkPaint())

internal actual val ImageBitmap.memorySize: Int get() = asAndroidBitmap().byteCount
