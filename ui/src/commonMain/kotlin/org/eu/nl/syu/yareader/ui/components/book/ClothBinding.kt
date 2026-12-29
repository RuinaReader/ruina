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

package org.eu.nl.syu.yareader.ui.components.book

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.abs
import org.eu.nl.syu.yareader.ui.theme.PrintedText
import org.eu.nl.syu.yareader.ui.theme.draw

/** What a book without a cover gets: a cloth binding with a stamped pattern, made from its title. */
object ClothBinding {
    /** Cloth and foil. */
    private val PAIRS = listOf(
        0xFF2F5E7A to 0xFFF2E3BE, 0xFF7A2F3A to 0xFFF0C987, 0xFF2E5B45 to 0xFFE9DDB0, 0xFF40366F to 0xFFE6C9F0,
        0xFF8A4B22 to 0xFFF6DDB3, 0xFF1F2F4F to 0xFFF0C26B, 0xFF5B5A2B to 0xFFF3EBC0, 0xFF6B2B57 to 0xFFF5C9B8
    ).map { (cloth, foil) -> Color(cloth) to Color(foil) }

    /** Takes some milliseconds. */
    fun paint(text: PrintedText, title: String, author: String, width: Int, height: Int): ImageBitmap {
        val seed = title.fold(7) { sum, char -> sum * 31 + char.code } and 0x7FFFFFFF
        val (cloth, foil) = PAIRS[seed % PAIRS.size]
        return ImageBitmap(width, height).apply {
            draw {
                drawRect(cloth)
                drawPattern(foil, petals = 4 + seed / 8 % 5, isFilled = seed / 64 % 2 == 0)
                drawFrame(Rect(size.width * .06f, size.width * .06f, size.width * .94f, size.height - size.width * .06f), foil, .012f)
                val label = Rect(size.width * .13f, size.height * .27f, size.width * .87f, size.height * .7f)
                drawRect(cloth, label.topLeft, label.size)
                val inner = label.deflate(size.width * .03f)
                drawFrame(inner, foil, .008f)
                drawLabel(text, title, author, inner, foil)
            }
        }
    }

    /** @param line as a part of the width of the cover. */
    private fun DrawScope.drawFrame(frame: Rect, color: Color, line: Float) =
        drawRect(color, frame.topLeft, frame.size, style = Stroke(size.width * line))

    private fun DrawScope.drawPattern(foil: Color, petals: Int, isFilled: Boolean) {
        val step = size.width / 5f
        val style = if (isFilled) Fill else Stroke(size.width * .007f)
        val margin = size.width * .08f
        clipRect(margin, margin, size.width - margin, size.height - margin) {
            var row = 0
            while (row * step * .86f < size.height + step) {
                for (column in 0..5) {
                    translate(column * step - (if (row % 2 == 0) step / 2 else 0f), row * step * .86f) {
                        for (i in 0 until petals) rotate(i * 360f / petals, Offset.Zero) {
                            drawOval(foil, Offset(-step * .08f, -step * .41f), Size(step * .16f, step * .34f), style = style)
                        }
                    }
                }
                row++
            }
        }
    }

    private fun DrawScope.drawLabel(text: PrintedText, title: String, author: String, label: Rect, foil: Color) {
        val room = (label.width * .88f).toInt().coerceAtLeast(1)
        val words = title.split(' ')
        var letters = size.width * .125f
        var name: TextLayoutResult
        do {
            name = text.layout(title, foil, letters, room, 4)
            val isBroken = words.any { text.layout(it, foil, letters).size.width > room }
            letters *= .9f
        } while ((name.size.height > label.height * .68f || isBroken) && letters > size.width * .05f)
        val by = if (author.isBlank()) null else text.layout(author, foil, size.width * .055f, room, weight = FontWeight.Normal)
        val total = name.size.height + (if (by == null) 0f else by.size.height + size.height * .025f)
        val left = label.center.x - room / 2f
        val top = label.center.y - total / 2f
        drawText(name, topLeft = Offset(left, top))
        if (by != null) drawText(by, topLeft = Offset(left, top + total - by.size.height))
    }

    /**
     * BookCovers makes a cover for a book without one: a letter on a plain colour. It is
     * stored like a real cover, so the only way to know it is to look at it.
     */
    fun isPlaceholder(cover: ImageBitmap, placeholderColor: Int): Boolean {
        if (cover.width < 8 || cover.height < 8) return false
        val places = arrayOf(.5f to .04f, .5f to .96f, .04f to .5f, .96f to .5f, .2f to .06f, .8f to .94f)
        val pixel = IntArray(1)
        fun colorAt(x: Int, y: Int) = cover.readPixels(pixel, x, y, 1, 1).let { pixel[0] }
        val first = colorAt(cover.width / 2, (cover.height * .04f).toInt())
        // The placeholder is the plain colour with a little white over it
        return isNear(first, placeholderColor, 46) && places.all { (x, y) ->
            isNear(colorAt((cover.width * x).toInt(), (cover.height * y).toInt()), first, 10)
        }
    }

    private fun isNear(a: Int, b: Int, tolerance: Int) =
        abs(a.red - b.red) <= tolerance &&
            abs(a.green - b.green) <= tolerance &&
            abs(a.blue - b.blue) <= tolerance
}
