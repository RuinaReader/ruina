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

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class PileLayoutTest {
    /** The horizontal places of all corners of a book that is turned around the point [pivot] on the ground. */
    private fun corners(pile: PileLayout, lean: PileLayout.Lean, pivot: Float, ratio: Float): List<Float> {
        val angle = Math.toRadians(lean.degrees.toDouble())
        val height = pile.width / ratio
        return listOf(0f, pile.width).flatMap { x ->
            listOf(0f, height).map { up -> (pile.start + lean.shift + pivot + (x - pivot) * cos(angle) + up * sin(angle)).toFloat() }
        }
    }

    @Test
    fun aPileKeepsAwayFromTheNextTile() {
        for (dp in listOf(1f, 2.75f, 4f)) for (tile in listOf(100f, 118f, 132f, 190f)) {
            val pile = PileLayout(tile * dp, dp)
            for (ratio in listOf(BookLook.MIN_RATIO, 2f / 3f, .82f)) {
                val all = pile.right.flatMap { corners(pile, it, 0f, ratio) } + corners(pile, pile.left, pile.width, ratio) +
                    listOf(pile.start, pile.start + pile.width)
                val limit = PileLayout.OVERHANG * dp + .01f * dp
                assertTrue("left of $tile: ${all.min()}", all.min() >= -limit)
                assertTrue("right of $tile: ${all.max()}", all.max() <= tile * dp + limit)
            }
        }
    }

    @Test
    fun theFirstBookIsAsLargeAsPossible() {
        val pile = PileLayout(100f, 1f)
        assertEquals(106f, pile.right.flatMap { corners(pile, it, 0f, BookLook.MIN_RATIO) }.max(), .01f)
        assertEquals(-6f, corners(pile, pile.left, pile.width, BookLook.MIN_RATIO).min(), .01f)
        assertTrue("${pile.width}", pile.width > 80f)
    }
}
