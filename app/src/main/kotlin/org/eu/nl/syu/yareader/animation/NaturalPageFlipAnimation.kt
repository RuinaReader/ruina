/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.animation

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import org.eu.nl.syu.yareader.image.bitmap
import org.eu.nl.syu.yareader.reader.PageImage

/** The page bends while it is turned, see [PaperTurn]. */
internal class NaturalPageFlipAnimation(
    dir: Int,
    private val page1: PageImage,
    private val page2: PageImage
) : AbstractAnimation(dir, page1.position.pageWidth - 1, isVertical = false) {
    private val width = page1.position.pageWidth
    private val height = page1.position.fullHeight
    private val turn = PaperTurn(width, isSpread = page1.position.pageMode == 2)
    private val from = Rect()
    private val to = Rect()
    private val shade = Paint()

    override fun renderFrame(canvas: Canvas): Boolean {
        if (page1.isReleased || page2.isReleased) return false
        val (turned, below) = if (direction > 0) page1 to page2 else page2 to page1
        turn.draw(object : PaperTurn.Sheets {
            override fun part(isTurned: Boolean, left: Int, right: Int, toLeft: Int, toRight: Int) {
                from.set(left, 0, right, height)
                to.set(toLeft, 0, toRight, height)
                canvas.drawBitmap((if (isTurned) turned else below).pixels.bitmap, from, to, null)
            }

            override fun shade(left: Int, right: Int, alpha: Int, isLight: Boolean) {
                shade.color = if (isLight) Color.argb(alpha, 255, 255, 255) else Color.argb(alpha, 0, 0, 0)
                canvas.drawRect(left.toFloat(), 0f, right.toFloat(), height.toFloat(), shade)
            }
        }, edge = if (direction > 0) width - motion.position else motion.position)
        return true
    }
}
