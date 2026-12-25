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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import androidx.annotation.WorkerThread
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withClip
import androidx.core.graphics.withRotation
import androidx.core.graphics.withTranslation
import org.eu.nl.syu.yareader.R
import kotlin.math.abs

/** What a book without a cover gets: a cloth binding with a stamped pattern, made from its title. */
internal object ClothBinding {
    /** Cloth and foil. */
    private val PAIRS = arrayOf(
        0xFF2F5E7A.toInt() to 0xFFF2E3BE.toInt(), 0xFF7A2F3A.toInt() to 0xFFF0C987.toInt(),
        0xFF2E5B45.toInt() to 0xFFE9DDB0.toInt(), 0xFF40366F.toInt() to 0xFFE6C9F0.toInt(),
        0xFF8A4B22.toInt() to 0xFFF6DDB3.toInt(), 0xFF1F2F4F.toInt() to 0xFFF0C26B.toInt(),
        0xFF5B5A2B.toInt() to 0xFFF3EBC0.toInt(), 0xFF6B2B57.toInt() to 0xFFF5C9B8.toInt()
    )

    @WorkerThread
    fun paint(context: Context, title: String, author: String, width: Int, height: Int): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val w = width.toFloat()
        val h = height.toFloat()
        val seed = title.fold(7) { sum, char -> sum * 31 + char.code } and 0x7FFFFFFF
        val (cloth, foil) = PAIRS[seed % PAIRS.size]
        canvas.drawColor(cloth)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        val petals = 4 + seed / 8 % 5
        val filled = seed / 64 % 2 == 0
        val step = w / 5f
        paint.color = foil
        paint.strokeWidth = w * .007f
        paint.style = if (filled) Paint.Style.FILL else Paint.Style.STROKE
        val petal = RectF(-step * .08f, -step * .41f, step * .08f, -step * .07f)
        val inner = RectF(w * .08f, w * .08f, w * .92f, h - w * .08f)
        canvas.withClip(inner) {
            var row = 0
            while (row * step * .86f < h + step) {
                for (column in 0..5) {
                    withTranslation(column * step - (if (row % 2 == 0) step / 2 else 0f), row * step * .86f) {
                        for (i in 0 until petals) withRotation(i * 360f / petals) { drawOval(petal, paint) }
                    }
                }
                row++
            }
        }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * .012f
        canvas.drawRect(w * .06f, w * .06f, w * .94f, h - w * .06f, paint)

        val label = RectF(w * .13f, h * .27f, w * .87f, h * .7f)
        paint.style = Paint.Style.FILL
        paint.color = cloth
        canvas.drawRect(label, paint)
        paint.color = foil
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * .008f
        label.inset(w * .03f, w * .03f)
        canvas.drawRect(label, paint)

        val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
        ink.color = foil
        ink.typeface = ResourcesCompat.getFont(context, R.font.literata_semibold)
        val room = (label.width() * .88f).toInt().coerceAtLeast(1)
        var size = w * .125f
        var name: StaticLayout
        do {
            ink.textSize = size
            name = layout(title, ink, room, 4)
            val broken = title.split(' ').any { ink.measureText(it) > room }
            size *= .9f
        } while ((name.height > label.height() * .68f || broken) && size > w * .05f)
        val small = TextPaint(ink)
        small.textSize = w * .055f
        small.typeface = ResourcesCompat.getFont(context, R.font.literata_regular)
        val by = layout(author, small, room, 1)
        val total = name.height + (if (author.isBlank()) 0f else by.height + h * .025f)
        val left = label.centerX() - room / 2f
        val top = label.centerY() - total / 2f
        canvas.withTranslation(left, top) { name.draw(this) }
        if (author.isNotBlank()) canvas.withTranslation(left, top + total - by.height) { by.draw(this) }
        return bitmap
    }

    private fun layout(text: String, paint: TextPaint, width: Int, lines: Int): StaticLayout =
        StaticLayout.Builder.obtain(text, 0, text.length, paint, width)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setLineSpacing(0f, .98f)
            .setMaxLines(lines)
            .setEllipsize(TextUtils.TruncateAt.END)
            .build()

    /**
     * BookCoverManager makes a cover for a book without one: a letter on a plain colour. It is
     * stored like a real cover, so the only way to know it is to look at it.
     */
    fun isPlaceholder(cover: Bitmap, placeholderColor: Int): Boolean {
        if (cover.width < 8 || cover.height < 8) return false
        val places = arrayOf(.5f to .04f, .5f to .96f, .04f to .5f, .96f to .5f, .2f to .06f, .8f to .94f)
        val first = cover.getPixel(cover.width / 2, (cover.height * .04f).toInt())
        // The placeholder is the plain colour with a little white over it
        return isNear(first, placeholderColor, 46) && places.all { (x, y) ->
            isNear(cover.getPixel((cover.width * x).toInt(), (cover.height * y).toInt()), first, 10)
        }
    }

    private fun isNear(a: Int, b: Int, tolerance: Int) =
        abs(Color.red(a) - Color.red(b)) <= tolerance &&
            abs(Color.green(a) - Color.green(b)) <= tolerance &&
            abs(Color.blue(a) - Color.blue(b)) <= tolerance
}
