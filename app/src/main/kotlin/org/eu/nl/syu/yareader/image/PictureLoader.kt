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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import androidx.annotation.RequiresApi
import org.eu.nl.syu.yareader.core.SRLog
import java.io.ByteArrayOutputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * A part of a picture: its centre in pixels of the picture, and how much it is enlarged.
 * With a [zoom] of 1 it is as large as the picture allows.
 */
data class PictureFrame(val centerX: Float, val centerY: Float, val zoom: Float)

/** Finds the part of a picture that becomes a cover. It never reaches past the edges of the picture. */
class PictureFraming(private val pictureWidth: Int, private val pictureHeight: Int, private val ratio: Float) {
    private val widest = min(pictureWidth.toFloat(), pictureHeight * ratio)

    val start: PictureFrame
        get() = PictureFrame(pictureWidth / 2f, pictureHeight / 2f, 1f)

    /** In pixels of the picture. */
    fun widthOf(frame: PictureFrame) = widest / frame.zoom

    fun heightOf(frame: PictureFrame) = widthOf(frame) / ratio

    /**
     * What is under the fingers stays there.
     *
     * @param shownWidth how wide the frame is on the screen; the other lengths are in the same unit.
     * @param focusX from the middle of the frame to the middle of the fingers.
     */
    fun moved(
        frame: PictureFrame, shownWidth: Float,
        panX: Float = 0f, panY: Float = 0f, zoomBy: Float = 1f, focusX: Float = 0f, focusY: Float = 0f
    ): PictureFrame {
        val zoom = (frame.zoom * zoomBy).coerceIn(1f, MAX_ZOOM)
        val before = widthOf(frame) / shownWidth
        val after = widest / zoom / shownWidth
        val halfWidth = widest / zoom / 2
        val halfHeight = halfWidth / ratio
        return PictureFrame(
            within(frame.centerX + focusX * before - (focusX + panX) * after, halfWidth, pictureWidth),
            within(frame.centerY + focusY * before - (focusY + panY) * after, halfHeight, pictureHeight),
            zoom
        )
    }

    // Rounding can make the frame a little larger than the picture
    private fun within(center: Float, half: Float, length: Int) =
        if (half * 2 >= length) length / 2f else center.coerceIn(half, length - half)

    companion object {
        const val MAX_ZOOM = 6f
    }
}

/** Pictures that the user has on the phone. */
object PictureLoader {
    private val log = SRLog.create("picture")

    /** Enough to be enlarged a few times and still be sharp as a cover, pixels. */
    private const val LONGEST_SIDE = 2400
    private const val COVER_WIDTH = 800
    private const val JPEG_QUALITY = 90

    /** @return the picture the right way up, or null if it can't be read */
    fun load(context: Context, uri: Uri): Bitmap? = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) decode(context, uri) else decodeOld(context, uri)
    } catch (e: Exception) {
        log.error("cannot read a picture", e)
        null
    } catch (_: OutOfMemoryError) {
        log.error("not enough memory for a picture")
        null
    }

    @RequiresApi(Build.VERSION_CODES.P)
    private fun decode(context: Context, uri: Uri): Bitmap =
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val scale = LONGEST_SIDE / max(info.size.width, info.size.height).toFloat()
            if (scale < 1f) {
                decoder.setTargetSize(
                    (info.size.width * scale).roundToInt().coerceAtLeast(1),
                    (info.size.height * scale).roundToInt().coerceAtLeast(1)
                )
            }
        }

    private fun decodeOld(context: Context, uri: Uri): Bitmap? {
        val data = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, options)
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (max(options.outWidth, options.outHeight) / options.inSampleSize > LONGEST_SIDE) options.inSampleSize *= 2
        val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size, options) ?: return null
        // Cameras save pictures as they were held, and only note how to turn them
        val degrees = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) 0f else {
            when (ExifInterface(data.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }
        if (degrees == 0f) return bitmap
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(degrees) }, true)
    }

    /** The part of [picture] in the [frame], as a JPEG that is small enough for the database. */
    fun cut(picture: Bitmap, framing: PictureFraming, frame: PictureFrame): ByteArray {
        val width = framing.widthOf(frame)
        val height = framing.heightOf(frame)
        val coverWidth = width.roundToInt().coerceIn(1, COVER_WIDTH)
        val coverHeight = (coverWidth * height / width).roundToInt().coerceAtLeast(1)
        val cover = Bitmap.createBitmap(coverWidth, coverHeight, Bitmap.Config.ARGB_8888)
        val matrix = Matrix().apply {
            setRectToRect(
                RectF(
                    frame.centerX - width / 2, frame.centerY - height / 2,
                    frame.centerX + width / 2, frame.centerY + height / 2
                ),
                RectF(0f, 0f, coverWidth.toFloat(), coverHeight.toFloat()), Matrix.ScaleToFit.FILL
            )
        }
        Canvas(cover).apply {
            // JPEG has no transparency: it would become black
            drawColor(Color.WHITE)
            drawBitmap(picture, matrix, Paint(Paint.FILTER_BITMAP_FLAG))
        }
        return ByteArrayOutputStream().use {
            cover.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, it)
            cover.recycle()
            it.toByteArray()
        }
    }
}
