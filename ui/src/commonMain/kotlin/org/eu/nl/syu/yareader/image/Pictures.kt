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
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.DrawScope
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget

// What Compose can do with pictures only in the way of each system

/** @param pixels alpha, red, green and blue of each pixel, not multiplied with alpha */
expect fun imageOf(pixels: IntArray, width: Int, height: Int): ImageBitmap

/** @return null if this is no picture, or there isn't enough memory for it */
expect fun decodePicture(data: ByteArray, width: Int): ImageBitmap?

/** Only as large as it has to be for [side], the shorter one. @return null if this is no picture */
expect fun decodeLargePicture(data: ByteArray, side: Int): ImageBitmap?

expect fun ImageBitmap.encodePng(): ByteArray?

expect fun ImageBitmap.encodeJpeg(quality: Int): ByteArray?

/**
 * A picture that the user has chosen, the right way up, and large enough to be enlarged a few times as a cover.
 *
 * @param address from the picker of pictures.
 * @return null if it can't be read.
 */
expect fun loadPicture(address: String): ImageBitmap?

/** For covers that the engine draws: many are kept, so they are small where the system can do that. */
expect val coverAllocator: PixelAllocator

expect val pictureAllocator: PixelAllocator

/** What the engine has drawn with one of the allocators. */
expect fun PixelTarget.toImageBitmap(): ImageBitmap

/** For a picture that was drawn and doesn't change any more: the graphics chip gets it only once. This one is not used again. */
expect fun ImageBitmap.finish(): ImageBitmap

/** Gives its memory back at once, if there are many of them one after another. */
expect fun ImageBitmap.release()

/**
 * Draws a picture that is bent upwards and downwards.
 *
 * @param columns how many parts it is cut into.
 * @param corners x and y of the upper corners of all parts, from the left, and then of the lower ones.
 */
expect fun DrawScope.drawBent(picture: ImageBitmap, columns: Int, corners: FloatArray)

/**
 * Draws a picture on a net of [columns] and [rows], with a shade for each of its knots.
 *
 * @param places x and y of the knots, row by row.
 * @param shades the colours that the picture is multiplied with there.
 */
internal expect fun Canvas.drawMesh(picture: ImageBitmap, columns: Int, rows: Int, places: FloatArray, shades: IntArray, paint: Paint)

/** In bytes. */
internal expect val ImageBitmap.memorySize: Int
