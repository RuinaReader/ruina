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

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.RadialGradientShader
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import org.eu.nl.syu.yareader.image.finish

/** What the app tells the running animation. Written on the main thread, read on the render thread. */
class OpeningSignals {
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
interface OpeningScene {
    /** Slow work, on a background thread. The scene must cope with frames drawn before it is done. */
    fun prepare()

    /** @return false when the animation is over. */
    fun draw(canvas: Canvas, now: Float): Boolean
}

/**
 * @property width of the screen, in pixels.
 * @property bookWidth of the closed book.
 * @property fontScale the size of text that was chosen for the device.
 */
class ClosedBook(val density: Float, val bookWidth: Float, val bookHeight: Float, val width: Int, val height: Int, val fontScale: Float = 1f) {
    val centerX = width / 2f
    val centerY = height / 2f

    /** The offset between the front cover and the back one, in the closed book. */
    val depth = 4f * density

    fun dp(value: Float) = value * density
}

/** The pictures of the book of the launch window. */
class OpeningPictures(val cover: ImageBitmap, val shadow: ImageBitmap, val loadEndpaper: () -> ImageBitmap?)

/** Drawing that both scenes share. */
internal class BookBrush(pictures: OpeningPictures, private val book: ClosedBook) {
    val cover = pictures.cover
    private val shadow = pictures.shadow
    val deskColor = DESK
    val boardColor = 0xFF14234A.toInt()
    val paperEdgeColor = 0xFFD9D2BE.toInt()

    val picturePaint = Paint().apply { filterQuality = FilterQuality.Medium }
    val fill = Paint()
    val punch = Paint().apply { blendMode = BlendMode.Clear }
    val leaf = LeafMesh()
    private val glowPaint = Paint()
    private var glowColor = 0

    /** Black at the left edge, nothing at the right one. */
    private val fade = ImageBitmap(64, 1).also { picture ->
        val paint = Paint()
        paint.shader = LinearGradientShader(Offset.Zero, Offset(64f, 0f), listOf(Color.Black, Color.Transparent))
        Canvas(picture).drawRect(0f, 0f, 64f, 1f, paint)
    }.finish()

    val eye = max(book.bookHeight * 3.1f, 1f)

    /** All of the screen in one colour. */
    fun flood(canvas: Canvas, color: Int) = box(canvas, 0f, 0f, book.width.toFloat(), book.height.toFloat(), color)

    /** Lamp light on the desk, brighter as the book opens. */
    fun desk(canvas: Canvas, color: Int, light: Int, glow: Float) {
        flood(canvas, color)
        if (glow <= 0f) return
        if (glowPaint.shader == null || glowColor != light) {
            glowColor = light
            glowPaint.shader = RadialGradientShader(
                Offset(book.centerX, book.centerY), max(book.width, book.height) * .62f, listOf(Color(light), Color(light and 0x00FFFFFF))
            )
        }
        glowPaint.alpha = glow.coerceIn(0f, 1f)
        canvas.drawRect(0f, 0f, book.width.toFloat(), book.height.toFloat(), glowPaint)
    }

    /** The shadow is a blurred rectangle with a margin around it. */
    fun shadow(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, alpha: Float = 1f) {
        val mx = (right - left) * SHADOW_MARGIN_X
        val my = (bottom - top) * SHADOW_MARGIN_Y
        picture(canvas, shadow, left - mx, top - my, right + mx, bottom + my, alpha)
    }

    fun box(canvas: Canvas, left: Float, top: Float, right: Float, bottom: Float, color: Int) {
        fill.color = Color(color)
        canvas.drawRect(left, top, right, bottom, fill)
    }

    fun picture(canvas: Canvas, picture: ImageBitmap, target: Rect, alpha: Float = 1f) =
        picture(canvas, picture, target.left, target.top, target.right, target.bottom, alpha)

    /** Compose can only put pictures at whole pixels by itself. */
    private fun picture(canvas: Canvas, picture: ImageBitmap, left: Float, top: Float, right: Float, bottom: Float, alpha: Float) {
        picturePaint.alpha = alpha.coerceIn(0f, 1f)
        canvas.saved {
            translate(left, top)
            scale((right - left) / picture.width, (bottom - top) / picture.height)
            drawImage(picture, Offset.Zero, picturePaint)
        }
        picturePaint.alpha = 1f
    }

    /** Darkness that starts at [from] and is gone at [to], on either side of it. */
    fun shade(canvas: Canvas, from: Float, to: Float, top: Float, bottom: Float, alpha: Float) {
        if (alpha <= 0f || from == to) return
        picturePaint.alpha = alpha.coerceIn(0f, 1f)
        canvas.saved {
            translate(from, top)
            scale((to - from) / fade.width, bottom - top)
            drawImage(fade, Offset.Zero, picturePaint)
        }
        picturePaint.alpha = 1f
    }

    /** The edges of the pages that still lie to the right (or already to the left) of [x]. */
    fun pageEdges(canvas: Canvas, x: Float, top: Float, bottom: Float, thickness: Float, left: Boolean) {
        if (thickness <= 0f) return
        val end = if (left) x - thickness else x + thickness
        box(canvas, min(x, end), top, max(x, end), bottom, paperEdgeColor)
        val step = book.dp(1.6f)
        var line = step
        while (line < thickness) {
            val lineX = if (left) x - line else x + line
            box(canvas, lineX, top, lineX + book.dp(.5f), bottom, 0x33453A20)
            line += step
        }
    }

    companion object {
        const val DESK = 0xFF0A1127.toInt()
        private const val SHADOW_MARGIN_X = 30f / 120f
        private const val SHADOW_MARGIN_Y = 30f / 192f
    }
}

/** Puts back everything about the canvas afterwards. */
internal inline fun Canvas.saved(block: Canvas.() -> Unit) {
    save()
    block()
    restore()
}

/** Everything that is drawn in it can be seen through. */
internal inline fun Canvas.faded(book: ClosedBook, alpha: Float, block: Canvas.() -> Unit) {
    if (alpha >= 1f) return block()
    saveLayer(Rect(0f, 0f, book.width.toFloat(), book.height.toFloat()), Paint().apply { this.alpha = alpha.coerceIn(0f, 1f) })
    block()
    restore()
}

internal fun progress(now: Float, start: Float, duration: Float): Float =
    if (duration <= 0f) 1f else ((now - start) / duration).coerceIn(0f, 1f)

internal fun mix(from: Float, to: Float, amount: Float): Float = from + (to - from) * amount

/** Slow at both ends. */
internal fun easeInOut(t: Float): Float = (.5f - .5f * cos(t * PI)).toFloat()

/** Leaves quickly and settles gently, like a page that falls. */
internal fun easeOut(t: Float): Float = 1f - (1f - t) * (1f - t) * (1f - t)
