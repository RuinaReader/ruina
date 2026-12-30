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

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import org.eu.nl.syu.yareader.image.finish
import org.eu.nl.syu.yareader.ui.components.book.mixColor
import org.eu.nl.syu.yareader.ui.components.book.ribbonScale

/**
 * A book opens: the cover swings aside, some pages fall, and the page that is read grows until it
 * is the screen. At startup that is the book of the last session, lying in the middle; in the
 * library it is the book that was tapped, which is picked up from its shelf.
 *
 * For the last book there is a picture of the page, see [LastBookSnapshot], so it can be on display
 * long before the engine has opened the book. Without one the book stays open on the desk, and its
 * pages keep turning until the reader has something to show. A big book can take a minute the first time.
 */
class LastBookScene(
    private val pictures: OpeningPictures,
    private val book: ClosedBook,
    private val signals: OpeningSignals,
    private val subject: OpeningBook
) : OpeningScene {
    private val brush = BookBrush(pictures, book)
    private val caption = OpeningCaption(book, subject)

    @Volatile
    private var jacket: ImageBitmap? = null
    @Volatile
    private var endpaper: ImageBitmap? = null
    @Volatile
    private var lastPage: ImageBitmap? = null
    @Volatile
    private var prepared = false
    @Volatile
    private var pageKnown = false
    @Volatile
    private var leaf: ImageBitmap? = null

    private val paper = subject.paperColor
    private val desk = subject.deskColor
    private var pageOnScreen = Rect.Zero
    private val pageWidth = book.width.toFloat()

    private var jacketSince = NOT_YET
    private var openSince = NOT_YET
    private var growSince = NOT_YET
    private var restSince = NOT_YET
    private var fadeSince = NOT_YET
    private var ribbonSince = NOT_YET
    private var ribbonLength = 0f
    private var tugSince = NOT_YET
    private val origin = subject.origin
    private var closed = Rect.Zero
    private var resting = Rect.Zero
    private var sheet = Rect.Zero
    private val ribbonTail = Path()
    private val grow = CubicBezierEasing(.5f, 0f, .15f, 1f)

    private val pace = if (subject.isLaunch) 1f else HURRY
    private val lidLength = 480f * pace
    private val growLength = 400f * pace
    private val fadeLength = 130f * pace

    /** When the first pages have fallen and the book still isn't loaded. */
    private val restAfter = 760f * pace

    override fun prepare() {
        // It is waited for
        jacket = subject.loadCover()
        leaf = paintLeaf()
        endpaper = subject.loadEndpaper()
        caption.prepare()
        prepared = true
        subject.loadPage(book.width, book.height)?.let { (picture, place) ->
            pageOnScreen = place
            lastPage = picture
        }
        pageKnown = true
    }

    /** A page of grey lines: it falls too fast to be read. */
    private fun paintLeaf(): ImageBitmap {
        val width = (book.bookWidth * .7f).toInt()
        val height = (book.bookHeight * .7f).toInt()
        val picture = ImageBitmap(width, height)
        val canvas = Canvas(picture)
        val ink = Paint()
        ink.color = Color(paper)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), ink)
        ink.color = Color(mixColor(paper, subject.inkColor, .42f))
        val step = height / 30f
        val inset = width * .13f
        for (i in 3 until 28) {
            val ends = i % 6 == 2
            val right = if (ends) width * (.4f + (i * 37 % 40) / 100f) else width - inset
            val left = if (i % 6 == 3) inset * 1.5f else inset
            canvas.drawRect(left, i * step, right, i * step + step * .34f, ink)
        }
        return picture.finish()
    }

    override fun draw(canvas: Canvas, now: Float): Boolean {
        // It still lies on its shelf. Without its jacket it would be another book for a moment
        if (!subject.isLaunch && jacket == null && !prepared) return true
        advance(now)
        val fade = if (fadeSince == NOT_YET) 0f else progress(now, fadeSince, fadeLength)
        if (fade >= 1f) return false
        canvas.faded(book, 1f - fade) { drawBook(this, now) }
        return true
    }

    private fun advance(now: Float) {
        // A book from the shelf is in its jacket from the start
        if (jacketSince == NOT_YET && jacket != null) jacketSince = if (subject.isLaunch) now else now - 1000f
        // The jacket may come a moment after the first frame; a book without one opens in cloth.
        if (openSince == NOT_YET) {
            val still = subject.isLaunch && now < OpeningSignals.LAUNCH_WINDOW
            val dressed = jacketSince != NOT_YET && now >= jacketSince + 90f
            if (!still && (dressed || (prepared && jacket == null) || now > 400f)) openSince = now
            return
        }
        if (growSince == NOT_YET) {
            val opened = now >= openSince + lidLength * .42f
            if (opened && pageKnown && (lastPage != null || signals.ready)) growSince = now
            if (growSince == NOT_YET) {
                if (restSince == NOT_YET && pageKnown && now >= openSince + restAfter) restSince = now
                if (!(signals.ready && signals.skip)) return
            }
        }
        // An empty page has nothing to show once it is big: the real one takes over on the way
        val grown = growSince + if (lastPage != null) growLength else growLength * .5f
        if (fadeSince == NOT_YET && signals.ready && (signals.skip || now >= grown)) {
            fadeSince = now
            signals.leaving = true
        }
    }

    private fun drawBook(canvas: Canvas, now: Float) {
        val turn = if (openSince == NOT_YET) 0f else easeInOut(progress(now, openSince, lidLength))
        val size = if (growSince == NOT_YET) 0f else grow.transform(progress(now, growSince, growLength))
        val dressed = if (jacketSince == NOT_YET) 0f else progress(now, jacketSince, 180f)
        // While it waits for the reader, an open book has its spine in the middle.
        val spread = if (size > 0f) 1f - size else 1f
        val open = turn * spread
        val rest = if (restSince == NOT_YET) 0f else easeInOut(progress(now, restSince, REST_LENGTH))

        placeClosedBook(now)
        placeRestingBook()
        val lyingLeft = mix(closed.left + open * closed.width * .28f, resting.left, rest)
        val width = mix(mix(closed.width, resting.width, rest), pageWidth, size)
        val height = mix(mix(closed.height, resting.height, rest), book.height.toFloat(), size)
        val left = mix(lyingLeft, 0f, size)
        val top = mix(mix(closed.top, resting.top, rest), 0f, size)
        sheet = Rect(left, top, left + width, top + height)

        if (size < 1f) {
            if (subject.isLaunch) {
                brush.desk(canvas, mixColor(brush.deskColor, desk, dressed), subject.glowColor, .55f * turn)
            } else {
                // The shelf goes dark
                val night = progress(now, 0f, 200f * pace)
                brush.flood(canvas, (desk and 0x00FFFFFF) or ((255 * night).toInt() shl 24))
                if (night >= 1f) brush.desk(canvas, desk, subject.glowColor, .55f * turn)
            }
            brush.shadow(canvas, sheet.left - (if (turn > .5f) width * (turn - .5f) * 2f else 0f), sheet.top, sheet.right, sheet.bottom, 1f - size)
            val depth = book.depth * (1f - size)
            brush.box(canvas, sheet.left, sheet.top + depth, sheet.right + depth, sheet.bottom + depth, mixColor(brush.boardColor, subject.clothColor, dressed))
            brush.box(canvas, sheet.left, sheet.top + depth / 2, sheet.right + depth / 2, sheet.bottom + depth / 2, brush.paperEdgeColor)
        }
        if (turn >= .5f) drawLid(canvas, turn, dressed)
        if (turn > 0f) drawPage(canvas, now, size)
        drawFallingLeaves(canvas, now, size)
        if (restSince != NOT_YET) drawTurningLeaf(canvas, now)
        if (restSince != NOT_YET && size < 1f) caption.draw(canvas, now - restSince, signals.loaded, resting.bottom, 1f - size)
        if (turn < .5f) drawLid(canvas, turn, dressed)
        if (size >= 1f) {
            signals.showsPage = lastPage != null
            drawRibbon(canvas, now)
        }
    }

    /** Picked up from its shelf, a book comes to the middle while it opens. */
    private fun placeClosedBook(now: Float) {
        closed = Rect(
            book.centerX - book.bookWidth / 2f, book.centerY - book.bookHeight / 2f,
            book.centerX + book.bookWidth / 2f, book.centerY + book.bookHeight / 2f
        )
        if (subject.isLaunch) return
        val moved = easeInOut(progress(now, 0f, 420f * pace))
        if (origin == null) {
            // It comes up from the desk
            val away = (1f - moved) * .12f
            closed = Rect(
                closed.left + closed.width * away, closed.top + closed.height * away,
                closed.right - closed.width * away, closed.bottom - closed.height * away
            )
            return
        }
        closed = Rect(
            mix(origin.left, closed.left, moved), mix(origin.top, closed.top, moved),
            mix(origin.right, closed.right, moved), mix(origin.bottom, closed.bottom, moved)
        )
    }

    /** Open, with the spine in the middle and room for the caption below. Both pages have to fit on a phone. */
    private fun placeRestingBook() {
        val room = book.height - caption.height - book.dp(32f)
        val height = min(min(book.bookWidth, book.width * .44f) * book.bookHeight / book.bookWidth, room)
        val top = min(book.centerY - height / 2f, book.dp(16f) + (room - height) * .5f)
        resting = Rect(book.centerX, top, book.centerX + height * book.bookWidth / book.bookHeight, top + height)
    }

    private fun drawPage(canvas: Canvas, now: Float, size: Float) {
        brush.box(canvas, sheet.left, sheet.top, sheet.right, sheet.bottom, paper)
        val picture = lastPage
        if (picture != null) {
            // The picture was taken at full size: scale it to the width the page has now.
            val scale = sheet.width / pageWidth
            val part = Rect(
                sheet.left + pageOnScreen.left * scale, sheet.top + pageOnScreen.top * scale,
                sheet.left + pageOnScreen.right * scale, sheet.top + pageOnScreen.bottom * scale
            )
            canvas.saved {
                clipRect(sheet)
                brush.picture(this, picture, part)
            }
        } else {
            leaf?.let { brush.picture(canvas, it, sheet, 1f - size) }
        }
        brush.shade(canvas, sheet.left, sheet.left + sheet.width * .1f, sheet.top, sheet.bottom, .38f * (1f - size))
    }

    private fun drawFallingLeaves(canvas: Canvas, now: Float, size: Float) {
        val picture = leaf ?: return
        if (openSince == NOT_YET) return
        for (order in 0..1) for (n in 0 until LEAVES) {
            val i = if (order == 0) LEAVES - 1 - n else n
            val turn = easeInOut(progress(now, openSince + lidLength * .38f + i * 58f * pace, 340f * pace))
            // The last one stays, as the page on the left
            if (turn >= 1f && (i < LEAVES - 1 || (size > 0f && restSince == NOT_YET))) continue
            if ((order == 0) == (turn < .5f) && turn > 0f) drawLeaf(canvas, picture, turn)
        }
    }

    /** Page after page, as long as it takes. The last one still lands when the book is ready. */
    private fun drawTurningLeaf(canvas: Canvas, now: Float) {
        val picture = leaf ?: return
        val since = now - restSince - TURN_PAUSE
        if (since < 0f) return
        val started = now - since % TURN_EVERY
        if (growSince != NOT_YET && started > growSince) return
        val turn = easeInOut(progress(now, started, TURN_LENGTH))
        if (turn > 0f && turn < 1f) drawLeaf(canvas, picture, turn)
    }

    private fun drawLeaf(canvas: Canvas, picture: ImageBitmap, turn: Float) {
        brush.leaf.draw(
            canvas, picture, picture, sheet, turn, 1.1f, .14f, brush.eye * sheet.height / book.bookHeight,
            book.centerX, sheet.center.y, brush.picturePaint
        )
    }

    private fun drawLid(canvas: Canvas, turn: Float, dressed: Float) {
        val inside = endpaper ?: brush.cover
        val eye = brush.eye * sheet.height / book.bookHeight
        val outside = jacket
        if (outside == null || dressed < 1f) {
            brush.leaf.draw(canvas, brush.cover, inside, sheet, turn, 0f, 0f, eye, book.centerX, sheet.center.y, brush.picturePaint)
        }
        if (outside != null && dressed > 0f) {
            brush.picturePaint.alpha = dressed
            brush.leaf.draw(canvas, outside, inside, sheet, turn, 0f, 0f, eye, book.centerX, sheet.center.y, brush.picturePaint)
            brush.picturePaint.alpha = 1f
        }
    }

    /** Only when the engine needs noticeably longer than the animation, or is waited for. A touch pulls at it. */
    private fun drawRibbon(canvas: Canvas, now: Float) {
        if (ribbonSince == NOT_YET) ribbonSince = now
        if (tugSince == NOT_YET && signals.hasWaitingTouch) tugSince = now
        val waited = now - ribbonSince
        val goal = when {
            signals.ready -> 0f
            waited < 450f && tugSince == NOT_YET -> 0f
            else -> .25f + .75f * min(1f, signals.step / OpeningSignals.STEPS.toFloat() * .7f + waited / 12000f)
        }
        ribbonLength += (goal - ribbonLength) * .14f
        if (ribbonLength < .01f) return
        val pulled = if (tugSince == NOT_YET) 0f else (now - tugSince).let { .3f * sin(it / 85f) * exp(-it / 260f) }
        val width = book.dp(28f) * ribbonScale
        val length = max(width, book.dp(170f) * (ribbonLength + pulled))
        val right = pageWidth - book.dp(36f)
        // Its shadow on the page
        brush.box(canvas, right, 0f, right + book.dp(2f), length + width * .3f, 0x30000000)
        brush.box(canvas, right - width, 0f, right, length, subject.ribbonColor)
        ribbonTail.rewind()
        ribbonTail.moveTo(right - width, length - .5f)
        ribbonTail.lineTo(right, length - .5f)
        ribbonTail.lineTo(right, length + width * .5f)
        ribbonTail.lineTo(right - width / 2f, length)
        ribbonTail.lineTo(right - width, length + width * .5f)
        ribbonTail.close()
        canvas.drawPath(ribbonTail, brush.fill)
        // It is brighter along one side
        brush.box(canvas, right - width, 0f, right - width * .8f, length, 0x29FFFFFF)
    }

    private companion object {
        const val NOT_YET = -1f
        const val LEAVES = 5
        /** Who has tapped a book wants to read: from the shelf to the page all of it has to take less than half a second. */
        const val HURRY = .5f
        const val REST_LENGTH = 420f
        const val TURN_PAUSE = 250f
        const val TURN_LENGTH = 760f
        const val TURN_EVERY = 1250f
    }
}
