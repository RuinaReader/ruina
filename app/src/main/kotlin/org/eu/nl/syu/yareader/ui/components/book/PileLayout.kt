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
package org.eu.nl.syu.yareader.ui.components.book

import kotlin.math.cos
import kotlin.math.sin

/**
 * Where the books of a pile are in their tile.
 *
 * They lean out of it on both sides, but by no more than [OVERHANG]: the next tile begins only 18 dp further
 * on, and can be a pile too. The first book is as large as that allows, and equally large in every pile.
 *
 * @param tile the width of the tile in pixels.
 * @param dp how many pixels one dp has.
 */
internal class PileLayout(tile: Float, dp: Float) {
    /** A book behind the first one: how far it is moved, and by how many degrees it is turned around the corner it stands on. */
    class Lean(val shift: Float, val degrees: Float)

    /** The nearest first. They stand on their left corner. */
    val right = listOf(Lean(3f * dp, 2.25f), Lean(6f * dp, 4.5f))

    /** It stands on its right corner. */
    val left = Lean(-2f * dp, -3.5f)

    /** The width of each book. */
    val width: Float

    /** Where the first book begins. */
    val start: Float

    init {
        val far = right.last()
        // How far the corners at the top get, for a book of width 1 that is as tall as they can be
        val reachRight = cos(radians(far.degrees)) + TALLEST * sin(radians(far.degrees))
        val reachLeft = cos(radians(left.degrees)) + TALLEST * sin(radians(-left.degrees)) - 1f
        width = (tile + 2 * OVERHANG * dp - far.shift + left.shift) / (reachRight + reachLeft)
        start = width * reachLeft - left.shift - OVERHANG * dp
    }

    private fun radians(degrees: Float) = degrees * Math.PI.toFloat() / 180f

    companion object {
        /** In dp. */
        const val OVERHANG = 6f

        /** The height of the tallest cover in relation to its width. */
        const val TALLEST = 1f / BookLook.MIN_RATIO
    }
}
