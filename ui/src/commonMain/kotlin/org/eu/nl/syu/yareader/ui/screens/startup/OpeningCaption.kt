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

import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import kotlin.math.exp
import kotlin.math.min
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.components.book.mixColor
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.reader.SLOW_AFTER
import org.eu.nl.syu.yareader.ui.screens.reader.VERY_SLOW_AFTER
import org.eu.nl.syu.yareader.ui.textOf

/** What stands below a book that takes long to load: its title and how far it is. */
internal class OpeningCaption(private val book: ClosedBook, private val subject: OpeningBook) {
    /** The room it needs below the book. */
    val height = book.dp(84f + 28f * book.fontScale.coerceIn(.85f, 1.3f))

    private val light = mixColor(subject.deskColor, 0xFFFFFFFF.toInt(), .9f)
    private val quiet = mixColor(subject.deskColor, 0xFFFFFFFF.toInt(), .62f)
    private val line = Paint()
    private val ribbon = visibleOn(subject.deskColor, subject.ribbonColor)
    private var shown = 0f
    private var known = 0f
    private var knownSince = 0f

    @Volatile
    private var title: TextLayoutResult? = null
    /** What to say to those who have to wait, and after how many ms. Each takes the place of the one before. */
    @Volatile
    private var notes: List<Pair<Float, TextLayoutResult>> = emptyList()

    fun prepare() {
        val width = min(book.width - book.dp(48f), book.dp(480f)).toInt()
        // The size of text that was chosen for the phone applies here too, within the room there is
        val scale = book.fontScale.coerceIn(.85f, 1.3f)
        title = layOut(subject.title, true, 20f * scale, light, width, 1)
        notes = listOf(
            NOTE_AFTER to subject.note,
            SLOW_AFTER.toFloat() to textOf(Res.string.book_opening_slow),
            VERY_SLOW_AFTER.toFloat() to textOf(Res.string.book_opening_very_slow)
        ).mapNotNull { (after, text) -> layOut(text, false, 14f * scale, quiet, width, 2)?.let { after to it } }
    }

    private fun layOut(text: String, isBold: Boolean, size: Float, color: Int, width: Int, lines: Int): TextLayoutResult? {
        if (text.isBlank()) return null
        return AppServices.current.printedText.layout(text, Color(color), book.dp(size), width, lines, if (isBold) FontWeight.SemiBold else FontWeight.Normal)
    }

    /**
     * @param waited how long the book has been waiting, in ms.
     * @param loaded 0..1
     */
    fun draw(canvas: Canvas, waited: Float, loaded: Float, bookBottom: Float, alpha: Float) {
        // Most books are there before anybody could read this
        val visible = progress(waited, 450f, 350f) * alpha
        if (visible <= 0f) return
        if (loaded > known) {
            known = loaded
            knownSince = waited
        }
        // The engine says nothing while it works out the styles, and that can take half of the time.
        // Until it does the line creeps on, slower and slower.
        val guess = (1f - known) * .45f * (1f - exp(-(waited - knownSince) / 9000f))
        shown += (known + guess - shown) * .1f
        var y = bookBottom + book.dp(24f)
        title?.let {
            draw(canvas, it, y, visible)
            y += it.size.height + book.dp(14f)
        }

        val width = min(book.width * .5f, book.dp(220f))
        val left = book.centerX - width / 2f
        val thickness = book.dp(3f)
        line.color = Color(light)
        line.alpha = .18f * visible
        canvas.drawRoundRect(left, y, left + width, y + thickness, thickness, thickness, line)
        line.color = Color(ribbon)
        line.alpha = visible
        canvas.drawRoundRect(left, y, left + width * shown.coerceIn(.02f, 1f), y + thickness, thickness, thickness, line)
        y += thickness + book.dp(16f)
        notes.forEachIndexed { i, (after, text) ->
            val next = notes.getOrNull(i + 1)?.first
            // One is gone before the next one comes
            val leaving = if (next == null) 0f else progress(waited, next - NOTE_FADE, NOTE_FADE)
            draw(canvas, text, y, progress(waited, after, NOTE_FADE) * (1f - leaving) * alpha)
        }
    }

    private fun draw(canvas: Canvas, text: TextLayoutResult, top: Float, alpha: Float) {
        if (alpha <= 0f) return
        canvas.saved {
            translate(book.centerX - text.size.width / 2f, top)
            text.multiParagraph.paint(this, text.layoutInput.style.color.copy(alpha = alpha))
        }
    }

    /** The same colour, lighter if it can't be told from the ground. */
    private fun visibleOn(ground: Int, color: Int): Int {
        var visible = color
        while (contrast(visible, ground) < 4f) visible = mixColor(visible, 0xFFFFFFFF.toInt(), .15f)
        return visible
    }

    private fun contrast(one: Int, other: Int): Float {
        val (dark, light) = listOf(Color(one).luminance(), Color(other).luminance()).sorted()
        return (light + .05f) / (dark + .05f)
    }

    companion object {
        private const val NOTE_AFTER = 1600f
        private const val NOTE_FADE = 500f
    }
}
