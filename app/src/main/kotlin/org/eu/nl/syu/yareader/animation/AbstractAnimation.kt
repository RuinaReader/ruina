/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.animation

import android.graphics.Canvas
import org.eu.nl.syu.yareader.reader.PageMotion

/**
 * The turn from one page to another.
 *
 * @param direction 1 to the next page, -1 to the previous one
 * @param end how far the page goes, in pixels
 */
abstract class AbstractAnimation(val direction: Int, end: Int, private val isVertical: Boolean) {
    val motion = PageMotion(end)

    /** How far the page has gone, negative towards the beginning of the book. */
    val position: Int get() = if (direction > 0) motion.position else -motion.position

    /** Moves the page to where the finger is, given by its distance from where it began. */
    fun follow(dX: Int, dY: Int) = motion.moveTo((if (isVertical) dY else dX) * -direction)

    /**
     * Render the frame on the canvas in the current animation state.
     *
     * @param canvas Canvas to draw.
     * @return true if the frame was successfully rendered, false otherwise.
     */
    abstract fun renderFrame(canvas: Canvas): Boolean
}
