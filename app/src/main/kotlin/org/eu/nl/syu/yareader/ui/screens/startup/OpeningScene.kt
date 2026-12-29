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
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import org.eu.nl.syu.yareader.R
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.PI

/** What the app tells the running animation. Written on the main thread, read on the render thread. */
internal class OpeningSignals {
    /** Number of loading steps that are done, 0..[STEPS]. */
    @Volatile
    var step = 0

    /** How much of the book has been loaded, 0..1. */
    @Volatile
    var loaded = 0f

    /** The screen behind the book is on display and the book may let go. */
    @Volatile
    var ready = false

    /** The reader tapped: hurry up. */
    @Volatile
    var skip = false

    /** The page that was read last fills the screen. What is done to it now is meant for the reader. */
    @Volatile
    var showsPage = false

    /** The page has been touched, and that has to wait until the reader is there. */
    @Volatile
    var hasWaitingTouch = false

    /** The scene is going away and shows what is behind it. Written by the scene. */
    @Volatile
    var leaving = false

    companion object {
        const val STEPS = 5

        /**
         * The system fades its launch window out over the first frames of the app. As long as it is
         * there the book has to lie still, or there are two of them.
         */
        const val LAUNCH_WINDOW = 160f
    }
}

/** A book opening. Everything except [prepare] runs on the render thread. */
internal interface OpeningScene {
    /** Slow work, on a background thread. The scene must cope with frames drawn before it is done. */
    fun prepare()

    /** @return false when the animation is over. */
    fun draw(canvas: Canvas, now: Float): Boolean
}

/** Where the closed book lies: the same place as in the startup_window drawable. */
internal class ClosedBook(context: Context, val width: Int, val height: Int) {
    val density = context.resources.displayMetrics.density
    val bookWidth = context.resources.getDimension(R.dimen.startup_book_width)
    val bookHeight = context.resources.getDimension(R.dimen.startup_book_height)
    val centerX = width / 2f
    val centerY = height / 2f

    /** The offset between the front cover and the back one, in the closed book. */
    val depth = 4f * density

    fun dp(value: Float) = value * density
}

/** Drawing that both scenes share. */
internal class BookBrush(context: Context, private val book: ClosedBook) {
    val cover: Bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.startup_cover, UNSCALED)
    private val shadow: Bitmap = BitmapFactory.decodeResource(context.resources, R.drawable.startup_shadow, UNSCALED)
    val deskColor = ContextCompat.getColor(context, R.color.startup_desk)
    val boardColor = ContextCompat.getColor(context, R.color.startup_board)
    val paperEdgeColor = ContextCompat.getColor(context, R.color.startup_paper_edge)

    val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    val punch = Paint().apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.CLEAR) }
    val leaf = LeafMesh()
    private val rect = RectF()
    private val glowPaint = Paint()
    private var glowColor = 0

    /** Black at the left edge, nothing at the right one. */
    private val fade = createBitmap(64, 1).also { bitmap ->
        val paint = Paint()
        paint.shader = LinearGradient(0f, 0f, 64f, 0f, Color.BLACK, Color.TRANSPARENT, Shader.TileMode.CLAMP)
        Canvas(bitmap).drawRect(0f, 0f, 64f, 1f, paint)
    }

    val eye = max(book.bookHeight * 3.1f, 1f)

    /** Lamp light on the desk, brighter as the book opens. */
    fun desk(canvas: Canvas, color: Int, light: Int, glow: Float) {
        canvas.drawColor(color)
        if (glow <= 0f) return
        if (glowPaint.shader == null || glowColor != light) {
            glowColor = light
            glowPaint.shader = RadialGradient(
                book.centerX, book.centerY, max(book.width, book.height) * .62f,
                light, light and 0x00FFFFFF, Shader.TileMode.CLAMP
            )
        }
        glowPaint.alpha = (255 * glow).toInt().coerceIn(0, 255)
        canvas.drawRect(0f, 0f, book.width.toFloat(), book.height.toFloat(), glowPaint)
    }

    /** The shadow bitmap is a blurred rectangle with a margin around it. */
    fun shadow(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, alpha: Float = 1f) {
        val mx = (right - left) * SHADOW_MARGIN_X
        val my = (bottom - top) * SHADOW_MARGIN_Y
        rect.set(left - mx, top - my, right + mx, bottom + my)
        bitmapPaint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        canvas.drawBitmap(shadow, null, rect, bitmapPaint)
        bitmapPaint.alpha = 255
    }

    fun box(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
        fill.color = color
        canvas.drawRect(left, top, right, bottom, fill)
    }

    fun bitmap(canvas: Canvas, bitmap: Bitmap, target: RectF, alpha: Float = 1f) {
        bitmapPaint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        canvas.drawBitmap(bitmap, null, target, bitmapPaint)
        bitmapPaint.alpha = 255
    }

    /** Darkness that starts at [from] and is gone at [to], on either side of it. */
    fun shade(canvas: Canvas, from: Float, to: Float, top: Float, bottom: Float, alpha: Float) {
        if (alpha <= 0f) return
        bitmapPaint.alpha = (255 * alpha).toInt().coerceIn(0, 255)
        if (to >= from) {
            rect.set(from, top, to, bottom)
            canvas.drawBitmap(fade, null, rect, bitmapPaint)
        } else {
            canvas.save()
            canvas.scale(-1f, 1f, from, 0f)
            rect.set(from, top, from + (from - to), bottom)
            canvas.drawBitmap(fade, null, rect, bitmapPaint)
            canvas.restore()
        }
        bitmapPaint.alpha = 255
    }

    /** The edges of the pages that still lie to the right (or already to the left) of [x]. */
    fun pageEdges(canvas: Canvas, x: Float, top: Float, bottom: Float, thickness: Float, left: Boolean) {
        if (thickness <= 0f) return
        val end = if (left) x - thickness else x + thickness
        box(canvas, min(x, end), top, max(x, end), bottom, paperEdgeColor)
        fill.color = 0x33453A20
        val step = book.dp(1.6f)
        var line = step
        while (line < thickness) {
            val lineX = if (left) x - line else x + line
            canvas.drawRect(lineX, top, lineX + book.dp(.5f), bottom, fill)
            line += step
        }
    }

    companion object {
        private const val SHADOW_MARGIN_X = 30f / 120f
        private const val SHADOW_MARGIN_Y = 30f / 192f
        private val UNSCALED = BitmapFactory.Options().apply { inScaled = false }
    }
}

internal fun progress(now: Float, start: Float, duration: Float): Float =
    if (duration <= 0f) 1f else ((now - start) / duration).coerceIn(0f, 1f)

internal fun mix(from: Float, to: Float, amount: Float): Float = from + (to - from) * amount

/** Slow at both ends. */
internal fun easeInOut(t: Float): Float = (.5f - .5f * cos(t * PI)).toFloat()

/** Leaves quickly and settles gently, like a page that falls. */
internal fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
