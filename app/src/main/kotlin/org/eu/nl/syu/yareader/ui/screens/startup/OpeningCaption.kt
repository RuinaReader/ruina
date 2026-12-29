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

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withTranslation
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.components.book.mixColor
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import kotlin.math.exp
import kotlin.math.min

/** What stands below a book that takes long to load: its title and how far it is. */
internal class OpeningCaption(private val context: Context, private val book: ClosedBook, private val subject: OpeningBook) {
    /** The room it needs below the book. */
    val height = book.dp(138f)

    private val light = mixColor(subject.deskColor, 0xFFFFFFFF.toInt(), .9f)
    private val quiet = mixColor(subject.deskColor, 0xFFFFFFFF.toInt(), .62f)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ribbon = visibleOn(subject.deskColor, subject.ribbonColor)
    private var shown = 0f
    private var known = 0f
    private var knownSince = 0f

    @Volatile
    private var title: StaticLayout? = null
    /** What to say to those who have to wait, and after how many ms. Each takes the place of the one before. */
    @Volatile
    private var notes: List<Pair<Float, StaticLayout>> = emptyList()

    fun prepare() {
        val width = min(book.width - book.dp(48f), book.dp(480f)).toInt()
        // The size of text that was chosen for the phone applies here too, within the room there is
        val scale = context.resources.configuration.fontScale.coerceIn(.85f, 1.3f)
        title = layOut(subject.title, R.font.literata_semibold, 20f * scale, light, width, 1)
        notes = listOf(
            NOTE_AFTER to subject.note,
            SLOW_AFTER to textOf(Res.string.book_opening_slow),
            VERY_SLOW_AFTER to textOf(Res.string.book_opening_very_slow)
        ).mapNotNull { (after, text) -> layOut(text, R.font.literata_regular, 14f * scale, quiet, width, 2)?.let { after to it } }
    }

    @Suppress("DEPRECATION")
    private fun layOut(text: String, font: Int, size: Float, color: Int, width: Int, lines: Int): StaticLayout? {
        if (text.isBlank()) return null
        val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
        ink.typeface = ResourcesCompat.getFont(context, font)
        ink.textSize = book.dp(size)
        ink.color = color
        val short = TextUtils.ellipsize(text, ink, width * lines * .94f, TextUtils.TruncateAt.END)
        return StaticLayout(short, ink, width, Layout.Alignment.ALIGN_CENTER, 1.1f, 0f, false)
    }

    /**
     * @param waited how long the book has been waiting, in ms.
     * @param loaded 0..1
     */
    fun draw(canvas: Canvas, waited: Float, loaded: Float, bookBottom: Float, alpha: Float) {
        val visible = progress(waited, 200f, 400f) * alpha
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
            y += it.height + book.dp(14f)
        }

        val width = min(book.width * .5f, book.dp(220f))
        val left = book.centerX - width / 2f
        val thickness = book.dp(3f)
        line.color = light
        line.alpha = (255 * .18f * visible).toInt()
        canvas.drawRoundRect(left, y, left + width, y + thickness, thickness, thickness, line)
        line.color = ribbon
        line.alpha = (255 * visible).toInt()
        canvas.drawRoundRect(left, y, left + width * shown.coerceIn(.02f, 1f), y + thickness, thickness, thickness, line)
        y += thickness + book.dp(16f)
        notes.forEachIndexed { i, (after, text) ->
            val next = notes.getOrNull(i + 1)?.first
            // One is gone before the next one comes
            val leaving = if (next == null) 0f else progress(waited, next - NOTE_FADE, NOTE_FADE)
            draw(canvas, text, y, progress(waited, after, NOTE_FADE) * (1f - leaving) * alpha)
        }
    }

    private fun draw(canvas: Canvas, text: StaticLayout, top: Float, alpha: Float) {
        if (alpha <= 0f) return
        text.paint.alpha = (255 * alpha).toInt()
        canvas.withTranslation(book.centerX - text.width / 2f, top) { text.draw(this) }
    }

    /** The same colour, lighter if it can't be told from the ground. */
    private fun visibleOn(ground: Int, color: Int): Int {
        var visible = color
        while (ColorUtils.calculateContrast(visible, ground) < 4.0) visible = mixColor(visible, 0xFFFFFFFF.toInt(), .15f)
        return visible
    }

    companion object {
        private const val NOTE_AFTER = 1600f
        private const val NOTE_FADE = 500f

        /** Also for the loading screen of the reader. */
        const val SLOW_AFTER = 5_000f
        const val VERY_SLOW_AFTER = 20_000f
    }
}
