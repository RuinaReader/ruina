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

package org.eu.nl.syu.yareader.reader

import org.eu.nl.syu.yareader.engine.PageInsets

/**
 * Where the screen ends or is interrupted: at round corners, cameras and the like.
 * In pixels, seen from the upper left corner of the page.
 */
data class ScreenShape(val corners: List<Corner>, val cutouts: List<Cutout>) {
    /** A quarter of a circle around ([x], [y]). Without a [radius] the corner is square. */
    data class Corner(val x: Int, val y: Int, val radius: Int)

    data class Cutout(val left: Int, val top: Int, val right: Int, val bottom: Int)

    /** For the engine: x, y and radius of the four corners, clockwise from the upper left one. */
    fun cornerValues(): IntArray = corners.flatMap { listOf(it.x, it.y, it.radius) }.toIntArray()

    /** For the engine: left, top, right and bottom of each. */
    fun cutoutValues(): IntArray = cutouts.flatMap { listOf(it.left, it.top, it.right, it.bottom) }.toIntArray()

    /** Seen from a point that is [dx] to the right and [dy] below. */
    fun movedBy(dx: Int, dy: Int) = ScreenShape(
        corners.map { it.copy(x = it.x - dx, y = it.y - dy) },
        cutouts.map { Cutout(it.left - dx, it.top - dy, it.right - dx, it.bottom - dy) }
    )

    /** What a page of this size has to leave free at its edges, so that nothing on it is behind a camera. */
    fun insets(width: Int, height: Int): PageInsets = cutouts
        .filter { it.right > 0 && it.bottom > 0 && it.left < width && it.top < height }
        .fold(PageInsets.NONE) { all, it ->
            val fromRight = width - it.left
            val fromBottom = height - it.top
            // From the edge where the least is lost
            when (minOf(it.bottom, fromBottom, it.right, fromRight)) {
                it.bottom -> all.copy(top = maxOf(all.top, it.bottom))
                fromBottom -> all.copy(bottom = maxOf(all.bottom, fromBottom))
                it.right -> all.copy(left = maxOf(all.left, it.right))
                else -> all.copy(right = maxOf(all.right, fromRight))
            }
        }

    companion object {
        val SQUARE = Corner(0, 0, 0)
        val PLAIN = ScreenShape(List(4) { SQUARE }, emptyList())
    }
}
