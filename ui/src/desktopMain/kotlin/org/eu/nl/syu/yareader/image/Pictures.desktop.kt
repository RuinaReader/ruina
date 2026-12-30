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

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.nativeCanvas
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.BlendMode
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.FilterTileMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode
import org.jetbrains.skia.Paint
import org.jetbrains.skia.SamplingMode
import org.jetbrains.skia.VertexMode

actual fun imageOf(pixels: IntArray, width: Int, height: Int): ImageBitmap {
    val bytes = ByteBuffer.allocate(pixels.size * BufferTarget.BYTES).order(ByteOrder.LITTLE_ENDIAN)
    bytes.asIntBuffer().put(pixels)
    return bitmapOf(bytes.array(), ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.UNPREMUL))
}

private fun bitmapOf(bytes: ByteArray, info: ImageInfo): ImageBitmap = Bitmap().run {
    installPixels(info, bytes, info.minRowBytes)
    // It never changes any more, so drawing needn't copy it
    setImmutable()
    asComposeImageBitmap()
}

actual fun decodePicture(data: ByteArray, width: Int): ImageBitmap? =
    decode(data)?.use { it.scaled(width, (width * it.height / it.width).coerceAtLeast(1)) }

actual fun decodeLargePicture(data: ByteArray, side: Int): ImageBitmap? = decode(data)?.use { picture ->
    val scale = (side / min(picture.width, picture.height).toFloat()).coerceAtMost(1f)
    picture.scaled((picture.width * scale).roundToInt().coerceAtLeast(1), (picture.height * scale).roundToInt().coerceAtLeast(1))
}

/** Skia can't decode what isn't a picture. */
private fun decode(data: ByteArray): Image? = try {
    Image.makeFromEncoded(data)
} catch (_: IllegalArgumentException) {
    null
}

actual fun ImageBitmap.encodePng(): ByteArray? =
    Image.makeFromBitmap(asSkiaBitmap()).use { it.encodeToData(EncodedImageFormat.PNG)?.use { data -> data.bytes } }

actual fun ImageBitmap.encodeJpeg(quality: Int): ByteArray? =
    Image.makeFromBitmap(asSkiaBitmap()).use { it.encodeToData(EncodedImageFormat.JPEG, quality)?.use { data -> data.bytes } }

/** Enough to be enlarged a few times and still be sharp as a cover, pixels. */
private const val LONGEST_SIDE = 2400

actual fun loadPicture(address: String): ImageBitmap? = try {
    // Skia turns it as the camera was held
    Image.makeFromEncoded(File(address).readBytes()).use { picture ->
        val scale = (LONGEST_SIDE / max(picture.width, picture.height).toFloat()).coerceAtMost(1f)
        picture.scaled((picture.width * scale).roundToInt().coerceAtLeast(1), (picture.height * scale).roundToInt().coerceAtLeast(1))
    }
} catch (e: IOException) {
    log.error("cannot read a picture", e)
    null
} catch (e: IllegalArgumentException) {
    log.error("this is no picture", e)
    null
}

private val log = SRLog.create("picture")

private fun Image.scaled(width: Int, height: Int): ImageBitmap? {
    val scaled = Bitmap()
    scaled.allocPixels(ImageInfo.makeN32Premul(width, height))
    val ok = scaled.peekPixels()?.use { pixels ->
        scalePixels(pixels, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), false)
    } ?: false
    if (!ok) {
        scaled.close()
        return null
    }
    scaled.setImmutable()
    return scaled.asComposeImageBitmap()
}

actual val coverAllocator: PixelAllocator = PixelAllocator { width, height -> BufferTarget.owned(width, height) }

actual val pictureAllocator: PixelAllocator = BufferTarget.ALLOCATOR

actual fun PixelTarget.toImageBitmap(): ImageBitmap {
    val target = this as BufferTarget
    try {
        val bytes = ByteArray(width * height * BufferTarget.BYTES)
        target.pixels.duplicate().rewind().get(bytes)
        return bitmapOf(bytes, ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
    } finally {
        target.close()
    }
}

actual fun ImageBitmap.finish(): ImageBitmap = apply { asSkiaBitmap().setImmutable() }

actual fun ImageBitmap.release() = asSkiaBitmap().close()

actual fun DrawScope.drawBent(picture: ImageBitmap, columns: Int, corners: FloatArray) {
    // Two triangles for each part
    val order = ShortArray(columns * 6) { i ->
        val column = i / 6
        (column + when (i % 6) { 0 -> 0; 1, 3 -> 1; 2, 5 -> columns + 1; else -> columns + 2 }).toShort()
    }
    val places = FloatArray(corners.size) { i ->
        val corner = i / 2
        if (i % 2 == 0) picture.width * (corner % (columns + 1)) / columns.toFloat() else if (corner > columns) picture.height.toFloat() else 0f
    }
    picture.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR).use { shader ->
        Paint().use { paint ->
            paint.shader = shader
            drawContext.canvas.nativeCanvas.drawVertices(VertexMode.TRIANGLES, corners, null, places, order, BlendMode.SRC_OVER, paint)
        }
    }
}

internal actual fun Canvas.drawMesh(picture: ImageBitmap, columns: Int, rows: Int, places: FloatArray, shades: IntArray, paint: androidx.compose.ui.graphics.Paint) {
    val order = ShortArray(columns * rows * 6)
    var i = 0
    for (row in 0 until rows) for (column in 0 until columns) {
        val corner = row * (columns + 1) + column
        for (knot in intArrayOf(0, 1, columns + 1, 1, columns + 2, columns + 1)) order[i++] = (corner + knot).toShort()
    }
    val parts = FloatArray(places.size) { k ->
        val knot = k / 2
        if (k % 2 == 0) picture.width * (knot % (columns + 1)) / columns.toFloat() else picture.height * (knot / (columns + 1)) / rows.toFloat()
    }
    picture.asSkiaBitmap().makeShader(FilterTileMode.CLAMP, FilterTileMode.CLAMP, SamplingMode.LINEAR).use { shader ->
        Paint().use { ink ->
            ink.setAlphaf(paint.alpha)
            ink.shader = shader
            nativeCanvas.drawVertices(VertexMode.TRIANGLES, places, shades, parts, order, BlendMode.MODULATE, ink)
        }
    }
}

internal actual val ImageBitmap.memorySize: Int get() = width * height * BufferTarget.BYTES
