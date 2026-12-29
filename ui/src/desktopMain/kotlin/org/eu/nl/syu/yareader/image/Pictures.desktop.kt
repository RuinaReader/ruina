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

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.FilterMipmap
import org.jetbrains.skia.FilterMode
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.MipmapMode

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

actual fun decodePicture(data: ByteArray, width: Int): ImageBitmap? {
    // It can't decode what isn't a picture
    val picture = try {
        Image.makeFromEncoded(data)
    } catch (_: IllegalArgumentException) {
        return null
    }
    val scaled = Bitmap()
    picture.use {
        scaled.allocPixels(ImageInfo.makeN32Premul(width, (width * it.height / it.width).coerceAtLeast(1)))
        val pixels = scaled.peekPixels() ?: return null
        if (!it.scalePixels(pixels, FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), false)) return null
    }
    scaled.setImmutable()
    return scaled.asComposeImageBitmap()
}

actual fun ImageBitmap.encodePng(): ByteArray? =
    Image.makeFromBitmap(asSkiaBitmap()).use { it.encodeToData(EncodedImageFormat.PNG)?.bytes }

actual val coverAllocator: PixelAllocator = BufferTarget.ALLOCATOR

actual val pictureAllocator: PixelAllocator = BufferTarget.ALLOCATOR

actual fun PixelTarget.toImageBitmap(): ImageBitmap {
    val bytes = ByteArray(width * height * BufferTarget.BYTES)
    (this as BufferTarget).pixels.duplicate().rewind().get(bytes)
    return bitmapOf(bytes, ImageInfo(width, height, ColorType.RGBA_8888, ColorAlphaType.PREMUL))
}

internal actual val ImageBitmap.memorySize: Int get() = width * height * BufferTarget.BYTES
