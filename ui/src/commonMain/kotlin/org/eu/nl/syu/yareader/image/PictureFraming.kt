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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import kotlin.math.min
import kotlin.math.roundToInt
import org.eu.nl.syu.yareader.ui.theme.draw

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

private const val COVER_WIDTH = 800

/** The part of this picture in the [frame], as a JPEG that is small enough for the database. */
fun ImageBitmap.cut(framing: PictureFraming, frame: PictureFrame): ByteArray {
    val width = framing.widthOf(frame)
    val height = framing.heightOf(frame)
    val coverWidth = width.roundToInt().coerceIn(1, COVER_WIDTH)
    val coverHeight = (coverWidth * height / width).roundToInt().coerceAtLeast(1)
    val cover = ImageBitmap(coverWidth, coverHeight)
    cover.draw {
        // JPEG has no transparency: it would become black
        drawRect(Color.White)
        withTransform({
            scale(coverWidth / width, coverHeight / height, Offset.Zero)
            translate(width / 2 - frame.centerX, height / 2 - frame.centerY)
        }) { drawImage(this@cut) }
    }
    return checkNotNull(cover.encodeJpeg(90))
}
