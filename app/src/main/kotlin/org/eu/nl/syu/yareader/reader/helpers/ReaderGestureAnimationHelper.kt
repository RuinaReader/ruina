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

package org.eu.nl.syu.yareader.reader.helpers

import kotlin.math.abs

internal class ReaderGestureAnimationHelper {
    fun isPageGestureTooSmall(vertPageShift: Boolean, dX: Int, dY: Int, threshold: Int): Boolean {
        return if (vertPageShift) abs(dY) < threshold else abs(dX) < threshold
    }

    fun resolvePageGestureDirection(vertPageShift: Boolean, dX: Int, dY: Int): Int {
        return if (vertPageShift) {
            if (dY < 0) 1 else -1
        } else {
            if (dX < 0) 1 else -1
        }
    }

    fun isScrollGestureTooSmall(dY: Int, threshold: Int): Boolean {
        return abs(dY) < threshold
    }

    fun resolveScrollGestureDirection(dY: Int): Int {
        return if (dY < 0) 1 else -1
    }
}