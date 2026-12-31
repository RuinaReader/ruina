/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.ui.screens.startup

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.eu.nl.syu.yareader.image.drawMesh

/**
 * One leaf of a book (or its cover) turning around the spine, seen in perspective.
 *
 * The leaf is cut into vertical strips. Each strip can stand at its own angle, which is what
 * makes paper bend: the free edge lags behind the part that is held at the spine.
 */
internal class LeafMesh {
    private val xs = FloatArray(POINTS)
    private val ys = FloatArray(POINTS)
    private val angles = FloatArray(COLUMNS + 1)
    private val folds = IntArray(ROWS + 1)
    private val vertices = FloatArray(POINTS * 2)
    private val shades = IntArray(POINTS)

    /** How far the free edge is from the spine on screen, in the last leaf that was placed: for its shadow. */
    var edgeX = 0f
        private set

    /**
     * @param page the page while it lies flat on the right; its left edge is the spine.
     * @param turn 0 = flat on the right, 1 = flat on the left.
     * @param lag how much the free edge stays behind, in radians. 0 for a stiff cover.
     * @param twist how much the top corner is ahead of the bottom one, in radians.
     * @param eye distance of the viewer, in pixels.
     * @param bend how much it rises out of the fold while it lies there, 0 for something flat.
     */
    fun draw(
        canvas: Canvas,
        front: ImageBitmap,
        back: ImageBitmap,
        page: Rect,
        turn: Float,
        lag: Float,
        twist: Float,
        eye: Float,
        viewX: Float,
        viewY: Float,
        paint: Paint,
        bend: Float = 0f
    ) {
        place(page, turn, lag, twist, eye, viewX, viewY, bend)
        draw(canvas, front, back, paint)
    }

    /** Works out where it is, and [edgeX]: what lies below it has to be drawn first, with its shadow. */
    fun place(page: Rect, turn: Float, lag: Float, twist: Float, eye: Float, viewX: Float, viewY: Float, bend: Float) {
        val base = turn.coerceIn(0f, 1f) * PI.toFloat()
        val lift = sin(base)
        val strip = page.width / COLUMNS
        // Only near the ends of its way: a leaf in the air has no fold to rise from
        val lying = bend * cos(base) * cos(base) * cos(base)
        for (row in 0..ROWS) {
            val v = row / ROWS.toFloat()
            val y = page.top + page.height * v
            val rowBase = base + twist * lift * (.5f - v)
            var x = 0f
            var z = 0f
            for (column in 0..COLUMNS) {
                val u = column / COLUMNS.toFloat()
                val angle = (rowBase + lag * lift * (.35f - u)).coerceIn(0f, PI.toFloat()) + lying * RISE[column]
                if (column > 0) {
                    x += cos(angle) * strip
                    z += sin(angle) * strip
                }
                if (row == ROWS / 2) angles[column] = angle
                val scale = eye / (eye - z)
                val i = row * (COLUMNS + 1) + column
                xs[i] = viewX + (page.left + x - viewX) * scale
                ys[i] = viewY + (y - viewY) * scale
            }
        }
        edgeX = xs[(ROWS / 2) * (COLUMNS + 1) + COLUMNS]
    }

    /** Draws it where it was placed. */
    fun draw(canvas: Canvas, front: ImageBitmap, back: ImageBitmap, paint: Paint) {
        // Paper that is held at the spine goes over there first: from below, its back is seen up to a strip that is
        // another one in each row, and above it the front of what lags behind.
        var least = COLUMNS
        var most = 0
        for (row in 0..ROWS) {
            val first = row * (COLUMNS + 1)
            var strips = 0
            while (strips < COLUMNS && xs[first + strips + 1] < xs[first + strips]) strips++
            folds[row] = strips
            least = min(least, strips)
            most = max(most, strips)
        }
        if (most > 0) drawSide(canvas, back, true, paint)
        if (least < COLUMNS) drawSide(canvas, front, false, paint)
    }

    private fun drawSide(canvas: Canvas, picture: ImageBitmap, back: Boolean, paint: Paint) {
        for (row in 0..ROWS) {
            val fold = folds[row]
            for (column in 0..COLUMNS) {
                // The back is read from its free edge towards the spine.
                val shown = if (back) min(COLUMNS - column, fold) else max(column, fold)
                val i = row * (COLUMNS + 1) + column
                val s = row * (COLUMNS + 1) + shown
                vertices[i * 2] = xs[s]
                vertices[i * 2 + 1] = ys[s]
                val light = if (back) 1f - .36f * sin(angles[shown]) else 1f - .3f * sin(angles[shown])
                val grey = (255 * light).toInt().coerceIn(0, 255)
                shades[i] = 0xFF000000.toInt() or (grey * 0x10101)
            }
        }
        canvas.drawMesh(picture, COLUMNS, ROWS, vertices, shades, paint)
    }

    private companion object {
        const val COLUMNS = 14
        const val ROWS = 4
        const val POINTS = (COLUMNS + 1) * (ROWS + 1)

        /** The slope of a page in an open book: steep at the fold, and falling a little towards its edge. */
        val RISE = FloatArray(COLUMNS + 1) { (it / COLUMNS.toFloat()).let { u -> 1.1f * exp(-u / .1f) - .15f * u } }
    }
}
