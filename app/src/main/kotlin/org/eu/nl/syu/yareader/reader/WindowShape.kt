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

import android.annotation.SuppressLint
import android.graphics.Point
import android.os.Build
import android.view.RoundedCorner
import android.view.View
import android.view.WindowInsets
import androidx.annotation.RequiresApi

/** Of the window that this [view] is in. */
fun ScreenShape.Companion.ofWindow(view: View): ScreenShape {
    val insets = view.rootWindowInsets ?: return ScreenShape.PLAIN
    val corners = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) corners(insets) else oldCorners(view)
    val cutouts = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        insets.displayCutout?.boundingRects.orEmpty().map { ScreenShape.Cutout(it.left, it.top, it.right, it.bottom) }
    } else {
        emptyList()
    }
    return ScreenShape(corners, cutouts)
}

@RequiresApi(Build.VERSION_CODES.S)
private fun corners(insets: WindowInsets): List<ScreenShape.Corner> = listOf(
    RoundedCorner.POSITION_TOP_LEFT, RoundedCorner.POSITION_TOP_RIGHT,
    RoundedCorner.POSITION_BOTTOM_RIGHT, RoundedCorner.POSITION_BOTTOM_LEFT
).map { position ->
    insets.getRoundedCorner(position)?.let { ScreenShape.Corner(it.center.x, it.center.y, it.radius) } ?: ScreenShape.SQUARE
}

/** Before Android 12 apps are not told, but the system has always known it. */
@SuppressLint("DiscouragedApi", "InternalInsetResource")
@Suppress("DEPRECATION")
private fun oldCorners(view: View): List<ScreenShape.Corner> {
    fun radius(edge: String): Int = with(view.resources) {
        listOf("rounded_corner_radius_$edge", "rounded_corner_radius").firstNotNullOfOrNull { name ->
            getIdentifier(name, "dimen", "android").takeIf { it != 0 }?.let(::getDimensionPixelSize)?.takeIf { it > 0 }
        } ?: 0
    }

    val width = view.rootView.width
    val height = view.rootView.height
    val screen = Point().also { view.display?.getRealSize(it) }
    // The corners of the window are only those of the screen if it fills the screen
    if (width != screen.x || height != screen.y) return ScreenShape.PLAIN.corners
    val top = radius("top")
    val bottom = radius("bottom")
    return listOf(
        ScreenShape.Corner(top, top, top), ScreenShape.Corner(width - top, top, top),
        ScreenShape.Corner(width - bottom, height - bottom, bottom), ScreenShape.Corner(bottom, height - bottom, bottom)
    )
}
