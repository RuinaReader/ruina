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

package org.eu.nl.syu.yareader.ui.screens.reader

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ImageBitmap
import kotlin.math.max
import kotlin.math.min

/** @property scale how many pixels of the screen one of the picture has. @property corner the upper left one, on the screen */
data class PicturePlace(val scale: Float, val corner: Offset)

/** Where a picture can be in a window. It is in the middle if it is smaller, else there is never a gap at the side. */
class PictureRoom(private val picture: Size, private val window: Size) {
    private val fitting = min(window.width / picture.width, window.height / picture.height)

    /** As large as it can be without hiding a part. */
    val fit get() = within(fitting, Offset.Zero)

    /** @param at stays where it is */
    fun scaled(place: PicturePlace, scale: Float, at: Offset): PicturePlace {
        val allowed = scale.coerceIn(min(1f, fitting), max(MAX_SCALE, fitting))
        return within(allowed, at - (at - place.corner) * (allowed / place.scale))
    }

    fun moved(place: PicturePlace, by: Offset) = within(place.scale, place.corner + by)

    private fun within(scale: Float, corner: Offset) = PicturePlace(
        scale, Offset(within(corner.x, picture.width * scale, window.width), within(corner.y, picture.height * scale, window.height))
    )

    private fun within(start: Float, length: Float, available: Float) =
        if (length <= available) (available - length) / 2 else start.coerceIn(available - length, 0f)

    companion object {
        const val MAX_SCALE = 8f
    }
}

/** A picture of the book in front of its page. Everything is for the main thread. */
class OpenPicture(val picture: ImageBitmap) {
    private var window by mutableStateOf(Size.Zero)

    /** Null as long as it fits the window, also if that gets another size. */
    private var chosen by mutableStateOf<PicturePlace?>(null)

    /** Each use shows the buttons for a while. */
    var uses by mutableIntStateOf(0)
        private set

    private val room get() = PictureRoom(Size(picture.width.toFloat(), picture.height.toFloat()), window)

    /** Null until there is a window. */
    val place: PicturePlace? get() = if (window.isEmpty()) null else chosen?.let { room.moved(it, Offset.Zero) } ?: room.fit

    fun putInto(size: Size) {
        window = size
    }

    fun zoomBy(factor: Float, at: Offset = window.middle) = place?.let { scaleTo(it.scale * factor, at) } ?: Unit

    fun zoomIn(at: Offset = window.middle) = zoomBy(STEP, at)
    fun zoomOut() = zoomBy(1 / STEP)

    /** One pixel is one pixel. */
    fun showOriginal() = scaleTo(1f, window.middle)

    fun fit() {
        chosen = null
        uses++
    }

    private fun scaleTo(scale: Float, at: Offset) {
        chosen = room.scaled(place ?: return, scale, at)
        uses++
    }

    fun moveBy(way: Offset) {
        chosen = room.moved(place ?: return, way)
    }

    /** For keys: the parts of the picture that are to the right, or below, come nearer. */
    fun look(right: Int, down: Int) = moveBy(Offset(-right.toFloat(), -down.toFloat()) * (max(window.width, window.height) / 10))

    private companion object {
        const val STEP = 2f
        val Size.middle get() = Offset(width / 2, height / 2)
    }
}
