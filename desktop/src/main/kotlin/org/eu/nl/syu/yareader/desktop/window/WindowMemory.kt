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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.ui.window.WindowPlacement
import java.awt.Dimension
import java.awt.Rectangle
import kotlin.math.abs
import org.eu.nl.syu.yareader.settings.KeyValueStore

/** Where the window was when it was closed. */
class WindowMemory(private val store: KeyValueStore) {

    /** Where it is when it is neither maximized nor in full screen. Null at the first start. */
    var place: Rectangle?
        get() = store.getString(PLACE)?.split(' ')?.mapNotNull(String::toIntOrNull)?.takeIf { it.size == 4 && it[2] > 0 && it[3] > 0 }
            ?.let { (x, y, width, height) -> Rectangle(x, y, width, height) }
        set(value) {
            store.changeSoon(PLACE to value?.run { "$x $y $width $height" })
        }

    var isMaximized: Boolean
        get() = store.getString(MAXIMIZED) == "1"
        set(value) = store.changeSoon(MAXIMIZED to if (value) "1" else null)

    /** How wide the sidebar was drawn. */
    var sidebar: Int?
        get() = store.getString(SIDEBAR)?.toIntOrNull()?.takeIf { it > 0 }
        set(value) = store.changeSoon(SIDEBAR to value?.toString())

    val placement: WindowPlacement get() = if (isMaximized) WindowPlacement.Maximized else WindowPlacement.Floating

    companion object {
        private const val PLACE = "place"
        private const val MAXIMIZED = "maximized"
        private const val SIDEBAR = "sidebar"

        // So much of the window has to be on a screen to get hold of it
        private const val GRIP = 80

        /** A screen may be gone since then. @return null if nobody could reach the window at [place] */
        fun reachable(place: Rectangle, screens: List<Rectangle>): Rectangle? {
            val bar = Rectangle(place.x, place.y, place.width, 1)
            return place.takeIf { screens.any { screen -> screen.intersection(bar).run { width >= minOf(GRIP, place.width) && height > 0 } } }
        }

        // No frame is thicker. More than that was not the frame: some desktops choose the size of a window themselves
        private const val THICKEST_FRAME = 100

        /**
         * Java guesses how thick the frame of the window will be. Where it is wrong the window gets another size than
         * [wanted], and would become a bit smaller or larger with each start.
         *
         * @return what has to be added to the size of the window to get it again
         */
        fun lostToFrame(wanted: Dimension, actual: Dimension): Dimension {
            val lost = Dimension(wanted.width - actual.width, wanted.height - actual.height)
            return if (abs(lost.width) <= THICKEST_FRAME && abs(lost.height) <= THICKEST_FRAME) lost else Dimension()
        }

        /** In the middle of [screen], and no larger than fits well. */
        fun first(screen: Rectangle, scale: Float): Rectangle {
            val width = minOf((1080 * scale).toInt(), screen.width * 9 / 10)
            val height = minOf((820 * scale).toInt(), screen.height * 9 / 10)
            return Rectangle(screen.x + (screen.width - width) / 2, screen.y + (screen.height - height) / 2, width, height)
        }
    }
}
