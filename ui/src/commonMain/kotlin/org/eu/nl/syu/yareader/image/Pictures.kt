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
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget

// What Compose can do with pictures only in the way of each system

/** @param pixels alpha, red, green and blue of each pixel, not multiplied with alpha */
expect fun imageOf(pixels: IntArray, width: Int, height: Int): ImageBitmap

/** @return null if this is no picture, or there isn't enough memory for it */
expect fun decodePicture(data: ByteArray, width: Int): ImageBitmap?

expect fun ImageBitmap.encodePng(): ByteArray?

/** For covers that the engine draws: many are kept, so they are small where the system can do that. */
expect val coverAllocator: PixelAllocator

expect val pictureAllocator: PixelAllocator

/** What the engine has drawn with one of the allocators. */
expect fun PixelTarget.toImageBitmap(): ImageBitmap

/** In bytes. */
internal expect val ImageBitmap.memorySize: Int
