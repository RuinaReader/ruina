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
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.res.ResourcesCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withSave
import androidx.core.graphics.withTranslation
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textsOf
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min

/**
 * The app opens as a picture book. Every finished loading step turns a page, and at the end
 * the door of the last picture opens into the library.
 */
internal class StoryScene(
    private val context: Context,
    private val book: ClosedBook,
    private val signals: OpeningSignals
) : OpeningScene {
    private val brush = BookBrush(context, book)
    private val plates = StoryPlates()

    /** The size of one page when the book lies open; both pages have to fit on a phone. */
    private val openWidth = min(min(book.bookWidth, book.width * .46f), book.height * .8f * book.bookWidth / book.bookHeight)
    private val openHeight = openWidth * book.bookHeight / book.bookWidth
    private val margin = book.dp(4f)

    private val fronts = arrayOfNulls<Bitmap>(LEAVES)
    private val backs = arrayOfNulls<Bitmap>(LEAVES)
    @Volatile
    private var lastPlate: Bitmap? = null
    @Volatile
    private var endpaper: Bitmap? = null
    @Volatile
    private var painted = 0

    private val starts = FloatArray(LEAVES) { NOT_YET }
    private val lengths = FloatArray(LEAVES)
    private var exitStart = NOT_YET
    private val page = RectF()
    private val lid = RectF()
    private val part = RectF()
    private val door = RectF()
    private var cutStart = NOT_YET

    override fun prepare() {
        val width = (openWidth - margin).toInt().coerceAtLeast(1)
        val height = (openHeight - margin * 2).toInt().coerceAtLeast(1)
        val lines = textsOf(Res.array.startup_story)
        val painter = StoryPlates()
        endpaper = BitmapFactory.decodeResource(context.resources, R.drawable.startup_endpaper)
        // In reading order, so that the first pages can already turn while the rest is painted.
        for (i in 0 until LEAVES) {
            fronts[i] = if (i == 0) paintText(lines[0], width, height, true) else paintPlate(painter, i - 1, width, height)
            backs[i] = paintText(lines[i + 1], width, height, false)
            painted = i + 1
        }
        lastPlate = paintPlate(painter, LEAVES - 1, width, height)
        painted = LEAVES + 1
    }

    private fun paintPlate(painter: StoryPlates, index: Int, width: Int, height: Int): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        canvas.scale(width / StoryPlates.WIDTH, height / StoryPlates.HEIGHT)
        painter.paintLandscape(canvas, index / (LEAVES - 1f))
        return bitmap
    }

    private fun paintText(text: String, width: Int, height: Int, right: Boolean): Bitmap {
        val bitmap = createBitmap(width, height)
        val canvas = Canvas(bitmap)
        val paper = Paint()
        paper.shader = LinearGradient(
            if (right) 0f else width.toFloat(), 0f, if (right) width.toFloat() else 0f, 0f,
            intArrayOf(0xFFD8D2C0.toInt(), 0xFFF1ECDD.toInt(), 0xFFECE6D5.toInt()), floatArrayOf(0f, .16f, 1f),
            Shader.TileMode.CLAMP
        )
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paper)
        val ink = TextPaint(Paint.ANTI_ALIAS_FLAG)
        ink.color = 0xFF1C2F60.toInt()
        ink.textSize = width * .083f
        ink.typeface = ResourcesCompat.getFont(context, R.font.literata_regular)
        @Suppress("DEPRECATION")
        val layout = StaticLayout(
            text, ink, (width * .74f).toInt(), Layout.Alignment.ALIGN_CENTER, 1.18f, 0f, false
        )
        canvas.withTranslation(width * .13f, (height - layout.height) * .47f) { layout.draw(this) }
        return bitmap
    }

    override fun draw(canvas: Canvas, now: Float): Boolean {
        val hurry = signals.ready || signals.skip
        val lidTurn = easeInOut(progress(now, LID_START, LID_LENGTH))
        startPages(now, hurry)

        val exit = exitProgress(now)
        if (exit >= 1f) return false
        // Tapped: don't make anybody watch the rest
        if (cutStart == NOT_YET && signals.skip && signals.ready && exit <= 0f) {
            cutStart = now
            signals.leaving = true
        }
        val cut = if (cutStart == NOT_YET) 0f else progress(now, cutStart, 160f)
        if (cut >= 1f) return false

        val pageWidth = mix(book.bookWidth, openWidth, lidTurn)
        val pageHeight = mix(book.bookHeight, openHeight, lidTurn)
        val spine = mix(book.centerX - book.bookWidth / 2f, book.centerX, lidTurn)
        val top = book.centerY - pageHeight / 2f
        val inset = margin * lidTurn
        lid.set(spine, top, spine + pageWidth, top + pageHeight)
        page.set(spine, top + inset, spine + pageWidth - inset, top + pageHeight - inset)

        if (cut > 0f) canvas.saveLayerAlpha(0f, 0f, book.width.toFloat(), book.height.toFloat(), (255 * (1f - cut)).toInt())
        if (exit <= 0f || cut > 0f) {
            drawBook(canvas, now, lidTurn, pageWidth)
            if (cut > 0f) canvas.restore()
            return true
        }

        // Through the door: everything grows around it until there is only the door left.
        val unitX = page.width() / StoryPlates.WIDTH
        val unitY = page.height() / StoryPlates.HEIGHT
        door.set(
            page.left + StoryPlates.DOOR.left * unitX, page.top + StoryPlates.DOOR.top * unitY,
            page.left + StoryPlates.DOOR.right * unitX, page.top + StoryPlates.DOOR.bottom * unitY
        )
        val most = max(book.width / door.width(), book.height / door.height()) * 1.08f
        val move = easeInOut(exit)
        val scale = exp(ln(most) * move)
        canvas.withSave {
            translate(mix(door.centerX(), book.centerX, move), mix(door.centerY(), book.centerY, move))
            scale(scale, scale)
            translate(-door.centerX(), -door.centerY())
            drawBook(this, now, lidTurn, pageWidth)
            drawRect(door, brush.punch)
            val light = 1f - progress(exit, .18f, .5f)
            if (light > 0f) {
                brush.fill.color = StoryPlates.DOOR_LIGHT
                brush.fill.alpha = (255 * light).toInt()
                drawRect(door, brush.fill)
                brush.fill.alpha = 255
            }
        }
        return true
    }

    private fun startPages(now: Float, hurry: Boolean) {
        for (i in 0 until LEAVES) {
            if (starts[i] != NOT_YET) continue
            val previous = if (i == 0) LID_START + LID_LENGTH * .55f - 1f else starts[i - 1]
            val gap = if (i == 0) 0f else if (hurry) 34f else 200f
            val loaded = i == 0 || signals.step >= i || hurry
            // The page underneath has to be painted before this one may uncover it.
            if (loaded && painted >= i + 2 && now >= previous + gap) {
                starts[i] = now
                lengths[i] = if (hurry) 235f else 460f
                if (i > 0) fronts[i]?.let { leaveWalkerOn(it, i - 1, now) }
            }
            return
        }
    }

    private fun exitProgress(now: Float): Float {
        if (exitStart == NOT_YET) {
            val last = LEAVES - 1
            val turned = starts[last] != NOT_YET && now >= starts[last] + lengths[last] * .8f
            if (!turned || !signals.ready || cutStart != NOT_YET) return 0f
            exitStart = now
            signals.leaving = true
        }
        return progress(now, exitStart, EXIT_LENGTH).coerceAtLeast(.0001f)
    }

    private fun drawBook(canvas: Canvas, now: Float, lidTurn: Float, pageWidth: Float) {
        brush.desk(canvas, brush.deskColor, 0xFF2A4384.toInt(), .5f * lidTurn)
        val opened = progress(lidTurn, .5f, .5f)
        brush.shadow(canvas, lid.left - pageWidth * opened, lid.top, lid.right, lid.bottom)

        val depth = book.depth
        brush.box(canvas, lid.left, lid.top + depth, lid.right + depth, lid.bottom + depth, brush.boardColor)
        brush.box(
            canvas, lid.left, lid.top + depth / 2, lid.right + depth / 2, lid.bottom + depth / 2,
            if (lidTurn < .02f) brush.paperEdgeColor else brush.boardColor
        )
        val lidOnLeft = lidTurn >= .5f
        if (lidOnLeft) drawLid(canvas, lidTurn)

        var turned = 0
        while (turned < LEAVES && starts[turned] != NOT_YET && now >= starts[turned] + lengths[turned]) turned++
        var started = turned
        while (started < LEAVES && starts[started] != NOT_YET) started++

        // The two piles
        val leafEdge = book.dp(1.3f)
        if (lidTurn > .02f) {
            brush.pageEdges(canvas, page.right - margin * .2f, page.top, page.bottom, leafEdge * (LEAVES - started), false)
            // Reading painted first makes what was stored before it visible to this thread
            val right = if (started < LEAVES) (if (painted > started) fronts[started] else null) else lastPlate
            if (right != null) {
                brush.bitmap(canvas, right, page)
                val plate = started - 1
                if (plate >= 0) drawWalker(canvas, plate, now)
            } else {
                brush.box(canvas, page.left, page.top, page.right, page.bottom, PAPER)
            }
        }
        if (turned > 0) {
            part.set(page.left - page.width(), page.top, page.left, page.bottom)
            brush.pageEdges(canvas, part.left, part.top, part.bottom, leafEdge * turned, true)
            backs[turned - 1]?.let { brush.bitmap(canvas, it, part) }
        }
        val gutter = page.width() * .11f
        if (lidTurn > .02f) brush.shade(canvas, page.left, page.left + gutter, page.top, page.bottom, .42f)
        if (turned > 0) brush.shade(canvas, page.left, page.left - gutter, page.top, page.bottom, .3f)

        // Pages in the air, the ones on top last
        for (i in started - 1 downTo turned) if (turnOf(i, now) < .5f) drawLeaf(canvas, i, now)
        for (i in turned until started) if (turnOf(i, now) >= .5f) drawLeaf(canvas, i, now)
        if (!lidOnLeft) drawLid(canvas, lidTurn)
    }

    private fun drawLid(canvas: Canvas, turn: Float) {
        val inside = endpaper ?: brush.cover
        brush.leaf.draw(
            canvas, brush.cover, inside, lid, turn, 0f, 0f, brush.eye, book.centerX, book.centerY, brush.bitmapPaint
        )
    }

    private fun turnOf(i: Int, now: Float) = easeInOut(progress(now, starts[i], lengths[i]))

    private fun drawLeaf(canvas: Canvas, i: Int, now: Float) {
        val front = fronts[i] ?: return
        val back = backs[i] ?: return
        val turn = turnOf(i, now)
        val lift = 1f - abs(turn - .5f) * 2f
        // Its shadow on the page it leaves and on the one it will cover
        val edge = brush.leaf.edgeX
        if (turn < .5f) brush.shade(canvas, page.left, max(edge, page.left) + page.width() * .12f, page.top, page.bottom, .4f * lift)
        else brush.shade(canvas, page.left, page.left - page.width() * (.5f + turn * .5f), page.top, page.bottom, .3f * lift)
        brush.leaf.draw(
            canvas, front, back, page, turn, 1.15f, .16f, brush.eye, book.centerX, book.centerY, brush.bitmapPaint
        )
    }

    private fun drawWalker(canvas: Canvas, plate: Int, now: Float) {
        canvas.withSave {
            clipRect(page)
            translate(page.left, page.top)
            scale(page.width() / StoryPlates.WIDTH, page.height() / StoryPlates.HEIGHT)
            if (plate == LEAVES - 1 && exitStart != NOT_YET) plates.drawDoorLight(this, progress(now, exitStart, 150f))
            paintWalker(this, plate, now)
        }
    }

    /** A page that is about to turn takes the walker with it. */
    private fun leaveWalkerOn(bitmap: Bitmap, plate: Int, now: Float) {
        val canvas = Canvas(bitmap)
        canvas.scale(bitmap.width / StoryPlates.WIDTH, bitmap.height / StoryPlates.HEIGHT)
        paintWalker(canvas, plate, now)
    }

    private fun paintWalker(canvas: Canvas, plate: Int, now: Float) {
        val last = plate == LEAVES - 1
        val seconds = max(0f, now - starts[plate]) / 1000f
        val stride = min(seconds, if (last) 1.1f else 2.2f)
        plates.drawWalker(canvas, plate / (LEAVES - 1f), (if (last) 128f else 100f) + stride * 26f, stride)
    }

    private companion object {
        const val LEAVES = OpeningSignals.STEPS
        const val NOT_YET = -1f
        const val LID_START = OpeningSignals.LAUNCH_WINDOW
        const val LID_LENGTH = 300f
        const val EXIT_LENGTH = 340f
        const val PAPER = 0xFFF1ECDD.toInt()
    }
}
