/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2026 YAReader Contributors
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

import android.annotation.SuppressLint
import android.graphics.Point
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import androidx.annotation.RequiresApi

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

    companion object {
        private val SQUARE = Corner(0, 0, 0)
        val PLAIN = ScreenShape(List(4) { SQUARE }, emptyList())

        /** Of the window that this [view] is in. */
        fun ofWindow(view: View): ScreenShape {
            val insets = view.rootWindowInsets ?: return PLAIN
            val corners = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) corners(insets) else oldCorners(view)
            val cutouts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                insets.displayCutout?.boundingRects.orEmpty().map { Cutout(it.left, it.top, it.right, it.bottom) }
            } else {
                emptyList()
            }
            return ScreenShape(corners, cutouts)
        }

        @RequiresApi(Build.VERSION_CODES.S)
        private fun corners(insets: WindowInsets): List<Corner> = listOf(
            RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
            RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT
        ).map { position ->
            insets.getRoundedCorner(position)?.let { Corner(it.center.x, it.center.y, it.radius) } ?: SQUARE
        }

        /** Before Android 12 apps are not told, but the system has always known it. */
        @SuppressLint("DiscouragedApi", "InternalInsetResource")
        @Suppress("DEPRECATION")
        private fun oldCorners(view: View): List<Corner> {
            fun radius(edge: String): Int = with(view.resources) {
                listOf("rounded_corner_radius_$edge", "rounded_corner_radius").firstNotNullOfOrNull { name ->
                    getIdentifier(name, "dimen", "android").takeIf { it != 0 }?.let(::getDimensionPixelSize)?.takeIf { it > 0 }
                } ?: 0
            }

            val width = view.rootView.width
            val height = view.rootView.height
            val screen = Point().also { view.display?.getRealSize(it) }
            // The corners of the window are only those of the screen if it fills the screen
            if (width != screen.x || height != screen.y) return PLAIN.corners
            val top = radius("top")
            val bottom = radius("bottom")
            return listOf(
                Corner(top, top, top), Corner(width - top, top, top),
                Corner(width - bottom, height - bottom, bottom), Corner(bottom, height - bottom, bottom)
            )
        }
    }
}
