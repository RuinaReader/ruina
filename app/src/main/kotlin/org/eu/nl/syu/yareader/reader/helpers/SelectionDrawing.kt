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

package org.eu.nl.syu.yareader.reader.helpers

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.graphics.drawable.Drawable
import androidx.core.graphics.drawable.DrawableCompat
import kotlin.math.abs
import org.eu.nl.syu.yareader.core.AndroidUtils
import org.eu.nl.syu.yareader.engine.PagePoint
import org.eu.nl.syu.yareader.reader.SelectionTint
import org.eu.nl.syu.yareader.reader.TextSelection

/** Draws selected text over its page, with the two handles of the system that change it. */
class SelectionDrawing(context: Context) {
    /** @property visible the part of the picture that isn't empty */
    private class Handle(val picture: Drawable, val isStart: Boolean) {
        val visible: Rect = AndroidUtils.scanDrawableForVisibleArea(picture)

        /** Its tip is at the lower corner of the text. */
        fun boundsAt(place: PagePoint): Rect {
            val left = place.x - if (isStart) visible.right else visible.left
            val top = place.y - visible.top
            return Rect(left, top, left + picture.intrinsicWidth, top + picture.intrinsicHeight)
        }
    }

    private val start: Handle?
    private val end: Handle?

    /** Around a handle, a finger still means it. */
    private val reach = (REACH_DP * context.resources.displayMetrics.density).toInt()

    init {
        @SuppressLint("ResourceType")
        val attrs = context.obtainStyledAttributes(intArrayOf(android.R.attr.textSelectHandleLeft, android.R.attr.textSelectHandleRight))
        fun handle(index: Int, isStart: Boolean) = attrs.getDrawable(index)?.let { Handle(DrawableCompat.wrap(it).mutate(), isStart) }
        start = handle(0, isStart = true)
        end = handle(1, isStart = false)
        attrs.recycle()
    }

    private val tinted = Paint()

    fun draw(canvas: Canvas, marked: TextSelection.Marked, tint: SelectionTint, handleColor: Int?) {
        drawLines(canvas, marked, tint)
        for ((handle, place) in listOf(start to marked.start, end to marked.end)) {
            if (handle == null || place == null) continue
            handleColor?.let { DrawableCompat.setTint(handle.picture, it) }
            handle.picture.bounds = handle.boundsAt(place)
            handle.picture.draw(canvas)
        }
    }

    private fun drawLines(canvas: Canvas, marked: TextSelection.Marked, tint: SelectionTint) {
        tinted.color = tint.color
        tinted.xfermode = PorterDuffXfermode(if (tint.isLight) PorterDuff.Mode.SCREEN else PorterDuff.Mode.MULTIPLY)
        marked.forEachLine { left, top, right, bottom ->
            canvas.drawRect(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat(), tinted)
        }
    }

    /** @return true for the handle where the text begins, false for the other one, null if there is none at this place */
    fun handleAt(marked: TextSelection.Marked, x: Int, y: Int): Boolean? = listOf(start to marked.start, end to marked.end)
        .mapNotNull { (handle, place) -> if (handle == null || place == null) null else handle.isStart to handle.visibleAt(place) }
        .filter { (_, bounds) -> Rect(bounds).apply { inset(-reach, -reach) }.contains(x, y) }
        // Those of a short word are close to each other
        .minByOrNull { (_, bounds) -> abs(bounds.centerX() - x) + abs(bounds.centerY() - y) }?.first

    private fun Handle.visibleAt(place: PagePoint) = Rect(visible).apply { boundsAt(place).let { offset(it.left, it.top) } }

    /** Where the handles are. */
    fun bounds(marked: TextSelection.Marked): List<Rect> = listOfNotNull(marked.start?.let { start?.boundsAt(it) }, marked.end?.let { end?.boundsAt(it) })

    private companion object {
        const val REACH_DP = 12
    }
}
