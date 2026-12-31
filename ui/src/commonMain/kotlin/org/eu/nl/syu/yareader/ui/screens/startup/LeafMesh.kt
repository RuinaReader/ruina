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
import kotlin.math.abs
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
    val xs = FloatArray(POINTS)
    private val ys = FloatArray(POINTS)
    private val angles = FloatArray(COLUMNS + 1)
    private val folds = IntArray(ROWS + 1)
    private val vertices = FloatArray(POINTS * 2)
    private val shades = IntArray(POINTS)

    /** Screen position of the free edge halfway down the page. */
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

    private fun place(page: Rect, turn: Float, lag: Float, twist: Float, eye: Float, viewX: Float, viewY: Float, bend: Float) {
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

    private fun draw(canvas: Canvas, front: ImageBitmap, back: ImageBitmap, paint: Paint) {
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

    /** A fan of pages. All the strips straighten together at the vertical, where we change sides. */
    fun placePage(page: Rect, turn: Float, eye: Float, body: Float) {
        val base = turn * PI.toFloat()
        val tilt = cos(base)
        val curl = sin(base) * tilt
        val strip = page.width / COLUMNS
        val lying = .75f * body * tilt * tilt * tilt
        for (row in 0..ROWS) {
            val v = row / ROWS.toFloat()
            val y = page.height * (v - .5f)
            val twist = .18f * (.5f - v)
            var x = 0f
            var z = 0f
            for (column in 0..COLUMNS) {
                val u = column / COLUMNS.toFloat()
                val angle = base + curl * (.58f - u + twist) + lying * max(0f, RISE[column])
                if (column > 0) {
                    x += cos(angle) * strip
                    z += sin(angle) * strip
                }
                if (row == ROWS / 2) angles[column] = angle
                val i = row * (COLUMNS + 1) + column
                // Perspective along the spine only. A nearer edge must never grow past the page below it.
                xs[i] = page.left + x
                ys[i] = page.center.y + y * eye / (eye - z)
            }
        }
        edgeX = xs[(ROWS / 2) * (COLUMNS + 1) + COLUMNS]
        folds.fill(if (turn >= .5f) COLUMNS else 0)
    }

    val isLeft: Boolean get() = folds[0] == COLUMNS

    fun drawPage(canvas: Canvas, picture: ImageBitmap, paint: Paint) {
        drawSide(canvas, picture, isLeft, paint, .33f)
    }

    private val shadow = FloatArray((ROWS + 1) * 4)
    private val white = IntArray((ROWS + 1) * 2) { -1 }

    /** Follow the free edge down the sheet, stopping at the edges of the sheet below it. */
    fun castShadow(canvas: Canvas, page: Rect, below: LeafMesh?, fade: ImageBitmap, paint: Paint) {
        val direction = if (isLeft) -1f else 1f
        val width = abs(edgeX - page.left) / page.width
        val lift = sin(angles[COLUMNS])
        val reach = page.width * (.035f + .24f * lift)
        val strength = .39f * (1f - .55f * lift) * min(1f, width * 3f) * min(1f, lift * 9f)
        if (strength < .005f) return
        // Start under the paper, inside its softened edge.
        val inset = direction * min(width, .016f) * page.width
        for (row in 0..ROWS) {
            val last = row * (COLUMNS + 1) + COLUMNS
            val edge = xs[last] - inset
            val limit = below?.xs?.get(last) ?: (page.left + direction * page.width)
            val end = edge + direction * min(reach, abs(limit - edge))
            val y = page.top + page.height * row / ROWS
            shadow[4 * row] = edge
            shadow[4 * row + 1] = below?.heightAt(row, edge, direction) ?: y
            shadow[4 * row + 2] = end
            shadow[4 * row + 3] = below?.heightAt(row, end, direction) ?: y
        }
        paint.alpha = strength
        canvas.drawMesh(fade, 1, ROWS, shadow, white, paint)
        paint.alpha = 1f
    }

    private fun heightAt(row: Int, x: Float, direction: Float): Float {
        val first = row * (COLUMNS + 1)
        var i = first
        while (i < first + COLUMNS - 1 && direction * (xs[i + 1] - x) < 0f) i++
        val span = xs[i + 1] - xs[i]
        return if (span == 0f) ys[i] else mix(ys[i], ys[i + 1], (x - xs[i]) / span)
    }

    private fun drawSide(canvas: Canvas, picture: ImageBitmap, back: Boolean, paint: Paint, dim: Float = if (back) .36f else .3f) {
        for (row in 0..ROWS) {
            val fold = folds[row]
            for (column in 0..COLUMNS) {
                // The back is read from its free edge towards the spine.
                val shown = if (back) min(COLUMNS - column, fold) else max(column, fold)
                val i = row * (COLUMNS + 1) + column
                val s = row * (COLUMNS + 1) + shown
                vertices[i * 2] = xs[s]
                vertices[i * 2 + 1] = ys[s]
                val light = 1f - dim * sin(angles[shown])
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
