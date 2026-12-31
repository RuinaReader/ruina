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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import org.eu.nl.syu.yareader.image.finish
import org.eu.nl.syu.yareader.ui.components.book.mixColor
import org.eu.nl.syu.yareader.ui.components.book.ribbonScale

/**
 * A book opens: the cover swings aside, some pages fall, and the page that is read grows until it
 * is the screen, or both pages if the screen shows two. At startup that is the book of the last session, lying in the middle; in the
 * library it is the book that was tapped, which is picked up from its shelf.
 *
 * For the last book there is a picture of the page, see [LastBookSnapshot], so it can be on display
 * long before the engine has opened the book. Without one the book stays open on the desk, and its
 * pages keep turning until the reader has something to show. A big book can take a minute the first time.
 *
 * Somebody who has read in it before has left a bookmark on the right. The pages are turned until they get to it.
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
    private var rightPage: ImageBitmap? = null
    @Volatile
    private var leftPage: ImageBitmap? = null

    private val paper = subject.paperColor
    private val desk = subject.deskColor

    // By the light of a lamp paper has something of the room around it. Its own colour comes when it fills the screen
    private val litPaper = mixColor(paper, subject.glowColor, .055f)
    private val paperEdge = mixColor(litPaper, subject.inkColor, .13f)
    private val paperGap = mixColor(litPaper, subject.inkColor, .34f)
    private val board = subject.clothColor
    private val shadowColor = mixColor(desk, 0xFF000000.toInt(), .6f)
    private var pageOnScreen = Rect.Zero

    /** Then the whole open book becomes the screen, otherwise its right page. */
    private val isSpread = subject.showsTwoPages(book.width, book.height)
    private val pageWidth = if (isSpread) book.width / 2f else book.width.toFloat()
    private val fullPage = Rect(book.width - pageWidth, 0f, book.width.toFloat(), book.height.toFloat())

    private var jacketSince = NOT_YET
    private var openSince = NOT_YET
    private var growSince = NOT_YET
    private var restSince = NOT_YET
    private var fadeSince = NOT_YET
    private var ribbonSince = NOT_YET
    private var ribbonLength = 0f
    private var tugSince = NOT_YET

    /** When the leaf begins to turn under which the bookmark lies. */
    private var lastLeafSince = NOT_YET
    private val hasBookmark = subject.read > 0f && !subject.isLaunch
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
        rightPage = paintPage(isLeft = false)
        leftPage = paintPage(isLeft = true)
        endpaper = subject.loadEndpaper()?.let(::bindEndpaper)
        caption.prepare()
        prepared = true
        subject.loadPage(book.width, book.height)?.let { (picture, place) ->
            pageOnScreen = place
            lastPage = picture
        }
        pageKnown = true
    }

    /** A page whose words are only grey: from as far away as this nobody could read them. */
    private fun paintPage(isLeft: Boolean): ImageBitmap {
        val width = min(book.bookWidth, 640f).toInt()
        val height = (width * book.bookHeight / book.bookWidth).toInt()
        val picture = ImageBitmap(width, height)
        val canvas = Canvas(picture)
        val ink = Paint()
        ink.color = Color(litPaper)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), ink)

        ink.color = Color(mixColor(litPaper, subject.inkColor, .36f))
        val step = height * .0272f
        val letter = step * .32f
        val outer = width * .13f
        val inner = width * .115f
        val left = if (isLeft) outer else inner
        val right = width - if (isLeft) inner else outer
        val random = Random(if (isLeft) 5 else 11)
        fun word(from: Float, to: Float, y: Float) = canvas.drawRect(from, y, to, y + letter, ink)
        val number = letter * 2.2f
        word((left + right - number) / 2f, (left + right + number) / 2f, height * .925f)
        var untilNext = if (isLeft) 4 else 7
        var isFirst = false
        for (line in 0 until LINES) {
            val y = height * .095f + line * step
            val from = if (isFirst) left + step else left
            val isLast = --untilNext == 0
            val to = if (isLast) mix(left, right, .25f + .5f * random.nextFloat()) else right
            // A line is as wide as the others, whatever its words are
            val words = ArrayList<Float>()
            var room = to - from
            while (room > 0f) {
                val length = letter * (1.6f + 7f * random.nextFloat() * random.nextFloat() + 2f * random.nextFloat())
                words += length
                room -= length + letter * .8f
            }
            val stretch = (to - from + letter * .8f) / words.sumOf { (it + letter * .8f).toDouble() }.toFloat()
            var x = from
            for (length in words) {
                word(x, x + length * stretch, y)
                x += (length + letter * .8f) * stretch
            }
            isFirst = isLast
            if (isLast) untilNext = 3 + random.nextInt(6)
        }
        shadeFold(canvas, 0f, width.toFloat(), height.toFloat(), isLeft, 1f)
        // A mesh has hard steps at its edges. Where the picture ends before it, they can't be seen
        val soft = SOFT_EDGE * width / book.bookWidth
        val away = if (isLeft) 0f else width - soft
        canvas.drawRect(0f, 0f, width.toFloat(), soft, brush.punch)
        canvas.drawRect(0f, height - soft, width.toFloat(), height.toFloat(), brush.punch)
        canvas.drawRect(away, 0f, away + soft, height.toFloat(), brush.punch)
        return picture.finish()
    }

    private val foldPaint = Paint()

    /** Little light gets into the fold of an open book. It is darkest there, and the darkness is long gone in the middle of the page. */
    private fun shadeFold(canvas: Canvas, left: Float, right: Float, bottom: Float, isLeft: Boolean, alpha: Float) {
        val fold = if (isLeft) right else left
        val away = if (isLeft) left else right
        val steps = 24
        val colors = List(steps + 1) {
            val u = (it / steps.toFloat()).let { x -> x * x }
            val depth = .42f * exp(-u / .014f) + .27f * exp(-u / .07f) + .07f * exp(-u / .3f)
            Color(shadowColor).copy(alpha = depth.coerceIn(0f, 1f) * alpha)
        }
        val places = List(steps + 1) { (it / steps.toFloat()).let { x -> x * x } }
        foldPaint.shader = LinearGradientShader(Offset(fold, 0f), Offset(away, 0f), colors, places)
        canvas.drawRect(left, 0f, right, bottom, foldPaint)
    }

    /** The inside of the cover: marbled paper, with the cloth of the cover folded in around it. */
    private fun bindEndpaper(marble: ImageBitmap): ImageBitmap {
        val picture = ImageBitmap(marble.width, marble.height)
        val canvas = Canvas(picture)
        canvas.drawImage(marble, Offset.Zero, Paint())
        val ink = Paint()
        ink.color = Color(board)
        val rim = marble.width * .022f
        val width = marble.width.toFloat()
        val height = marble.height.toFloat()
        canvas.drawRect(0f, 0f, rim, height, ink)
        canvas.drawRect(0f, 0f, width, rim, ink)
        canvas.drawRect(0f, height - rim, width, height, ink)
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
            if (lastLeafSince == NOT_YET && signals.ready) {
                // The last one that falls anyway will do, if it hasn't shown yet what is below it
                val start = leafStart(LEAVES - 1)
                lastLeafSince = if (fallen(now, LEAVES - 1) < .15f) start else now
                leafedBefore = leafed
            }
            val arrived = !hasBookmark || lastLeafSince != NOT_YET && now >= lastLeafSince + LEAF_LENGTH * pace * .25f
            if (opened && pageKnown && (lastPage != null || signals.ready && arrived)) growSince = now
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
        leafed = when {
            openSince == NOT_YET -> 0f
            lastLeafSince != NOT_YET -> mix(leafedBefore, 1f, progress(now, lastLeafSince, LEAF_LENGTH * pace))
            // Nobody knows how long it takes: always further, and never quite there
            else -> .75f * (1f - exp(-(now - openSince) / 2500f))
        }
        val turn = if (openSince == NOT_YET) 0f else easeInOut(progress(now, openSince, lidLength))
        val size = if (growSince == NOT_YET) 0f else grow.transform(progress(now, growSince, growLength))
        val dressed = if (jacketSince == NOT_YET) 0f else progress(now, jacketSince, 180f)
        placeRestingBook()
        placeClosedBook(now)
        if (subject.isLaunch) {
            // While it waits for the reader, an open book has its spine in the middle.
            val rest = if (restSince == NOT_YET) 0f else easeInOut(progress(now, restSince, REST_LENGTH))
            val lyingLeft = closed.left + turn * (1f - size) * closed.width * .28f
            closed = between(Rect(lyingLeft, closed.top, lyingLeft + closed.width, closed.bottom), resting, rest)
        }
        sheet = between(closed, fullPage, size)
        // What makes it an object, and not a page
        val body = 1f - size
        val open = turn * body

        if (size < 1f) {
            if (subject.isLaunch) {
                brush.desk(canvas, mixColor(brush.deskColor, desk, dressed), subject.glowColor, .55f * turn)
            } else {
                // The shelf goes dark
                val night = progress(now, 0f, 200f * pace)
                brush.flood(canvas, (desk and 0x00FFFFFF) or ((255 * night).toInt() shl 24))
                if (night >= 1f) brush.desk(canvas, desk, subject.glowColor, .55f * turn)
            }
            drawBody(canvas, turn, open, body, dressed)
        }
        if (turn >= .5f) drawLid(canvas, turn, open, dressed)
        val landed = landedLeaves(now)
        if (landed > 0 && (size < 1f || isSpread)) drawLeftPage(canvas, landed / LEAVES.toFloat(), size)
        if (turn > 0f) {
            drawPage(canvas, turn, size)
            if (hasBookmark) drawBookmark(canvas, now, turn, body)
        }
        drawFallingLeaves(canvas, now, body)
        if (restSince != NOT_YET) drawTurningLeaf(canvas, now, body)
        if (restSince != NOT_YET && size < 1f) caption.draw(canvas, now - restSince, signals.loaded, resting.bottom, body)
        if (turn < .5f) drawLid(canvas, turn, open, dressed)
        if (size >= 1f) {
            signals.showsPage = lastPage != null
            drawRibbon(canvas, now)
        }
    }

    private fun between(from: Rect, to: Rect, amount: Float) = Rect(
        mix(from.left, to.left, amount), mix(from.top, to.top, amount), mix(from.right, to.right, amount), mix(from.bottom, to.bottom, amount)
    )

    /** How large the open book is, next to the closed one of the start. */
    private val scale get() = sheet.height / book.bookHeight

    /** The boards are a little larger than the pages. */
    private fun rim(open: Float) = book.dp(5f) * scale * open

    /** How far the way to the bookmark has been gone. */
    private var leafed = 0f
    private var leafedBefore = 0f

    /** All pages together. Those that were turned lie on the left. */
    private fun thickness(isLeft: Boolean): Float {
        val read = .12f + .76f * subject.read.coerceIn(0f, 1f) * leafed
        return book.dp(8f) * scale * if (isLeft) read else 1f - read
    }

    /**
     * What lies below the pages. A closed book is seen a little from the side, as on the picture of the launch window;
     * an open one lies there flat, with as much of it on the left as on the right.
     */
    private fun drawBody(canvas: Canvas, turn: Float, open: Float, body: Float, dressed: Float) {
        val depth = book.depth * body
        val flat = book.dp(7f) * open
        val left = sheet.left - if (turn > .5f) sheet.width * (turn - .5f) * 2f * body else 0f
        brush.shadow(canvas, left, sheet.top + flat, sheet.right + flat * .5f, sheet.bottom + flat * 1.6f, body)
        val cloth = mixColor(brush.boardColor, board, dressed)
        val rim = rim(open)
        val stack = thickness(isLeft = false)
        val side = mix(depth, stack + rim, open)
        val below = mix(depth, rim, open)
        brush.box(canvas, sheet.left, sheet.top + mix(depth, -rim, open), sheet.right + side, sheet.bottom + below, cloth)
        if (open > 0f) {
            // The spine, between the two boards
            val half = book.dp(4f) * scale
            brush.box(canvas, sheet.left - half * open, sheet.top - rim, sheet.left + half, sheet.bottom + below, mixColor(cloth, 0xFF000000.toInt(), .35f * open))
        }
        val edges = mix(depth / 2f, stack, open)
        brush.box(
            canvas, sheet.left, sheet.top + (1f - open) * depth / 2f, sheet.right + edges, sheet.bottom + (1f - open) * depth / 2f,
            mixColor(brush.paperEdgeColor, paperEdge, turn)
        )
        drawEdges(canvas, sheet.right, edges, open)
    }

    /** One page above the other, each a little further out than the one on it. */
    private fun drawEdges(canvas: Canvas, from: Float, width: Float, alpha: Float) {
        val step = book.dp(1.5f)
        val color = (paperGap and 0x00FFFFFF) or ((190 * alpha).toInt().coerceIn(0, 255) shl 24)
        val direction = if (width < 0f) -1f else 1f
        var x = step * .5f
        while (x < width * direction) {
            val at = from + x * direction
            brush.box(canvas, at, sheet.top, at + book.dp(.5f), sheet.bottom, color)
            x += step
        }
    }

    /**
     * From its shelf a book goes to where it lies open, in a single movement: most books are there before it has arrived,
     * and then the page grows out of wherever it is.
     */
    private fun placeClosedBook(now: Float) {
        closed = Rect(
            book.centerX - book.bookWidth / 2f, book.centerY - book.bookHeight / 2f,
            book.centerX + book.bookWidth / 2f, book.centerY + book.bookHeight / 2f
        )
        if (subject.isLaunch) return
        // Without a place on the shelf it comes up from the desk
        val from = origin ?: Rect(
            resting.left + resting.width * .12f, resting.top + resting.height * .12f, resting.right - resting.width * .12f, resting.bottom - resting.height * .12f
        )
        closed = between(from, resting, easeInOut(progress(now, 0f, MOVE_LENGTH * pace)))
    }

    /** Open, with the spine in the middle and room for the caption below. Both pages have to fit on a phone. */
    private fun placeRestingBook() {
        val room = book.height - caption.height - book.dp(32f)
        val height = min(min(book.bookWidth, book.width * .44f) * book.bookHeight / book.bookWidth, room)
        val top = min(book.centerY - height / 2f, book.dp(16f) + (room - height) * .5f)
        resting = Rect(book.centerX, top, book.centerX + height * book.bookWidth / book.bookHeight, top + height)
    }

    /** The page that is read, on the right. */
    private fun drawPage(canvas: Canvas, turn: Float, size: Float) {
        val body = 1f - size
        val picture = lastPage
        if (picture != null || size > 0f || rightPage == null) {
            brush.box(canvas, sheet.left, sheet.top, sheet.right, sheet.bottom, mixColor(litPaper, paper, if (picture != null) 1f else size))
        }
        if (picture != null) {
            drawPhotographed(canvas, picture, sheet, isLeft = false, body)
        } else if (size < 1f) {
            rightPage?.let { drawLying(canvas, it, isLeft = false, body, alpha = body) }
        }
        // It lies in the shadow of the cover until that is up
        if (turn < .5f) brush.box(canvas, sheet.left, sheet.top, sheet.right, sheet.bottom, ((110 * (1f - turn * 2f)).toInt() shl 24) or (shadowColor and 0x00FFFFFF))
    }

    /** What the last page looked like, taken at full size: it is scaled to the width that a page has now. */
    private fun drawPhotographed(canvas: Canvas, picture: ImageBitmap, page: Rect, isLeft: Boolean, body: Float) {
        val scale = sheet.width / pageWidth
        val x = sheet.left - fullPage.left * scale
        val part = Rect(
            x + pageOnScreen.left * scale, sheet.top + pageOnScreen.top * scale,
            x + pageOnScreen.right * scale, sheet.top + pageOnScreen.bottom * scale
        )
        canvas.saved {
            clipRect(page)
            brush.picture(this, picture, part)
            translate(0f, sheet.top)
            if (body > 0f) shadeFold(this, page.left, page.right, sheet.height, isLeft, body)
        }
    }

    /** The pages that have fallen, on the left. */
    private fun drawLeftPage(canvas: Canvas, amount: Float, size: Float) {
        val body = 1f - size
        val picture = leftPage ?: return
        val stack = thickness(isLeft = true) * amount * body
        val left = sheet.left - sheet.width
        brush.box(canvas, left - stack, sheet.top, sheet.left, sheet.bottom, paperEdge)
        drawEdges(canvas, left, -stack, body)
        if (!isSpread) return drawLying(canvas, picture, isLeft = true, body, alpha = 1f)
        // It is read as well, so the same happens to it as to the one on the right
        val page = Rect(left, sheet.top, sheet.left, sheet.bottom)
        val photograph = lastPage
        brush.box(canvas, page.left, page.top, page.right, page.bottom, mixColor(litPaper, paper, if (photograph != null) 1f else size))
        if (photograph != null) drawPhotographed(canvas, photograph, page, isLeft = true, body)
        else if (size < 1f) drawLying(canvas, picture, isLeft = true, body, alpha = body)
    }

    /** How many of the leaves that fall at first lie on the left. */
    private fun landedLeaves(now: Float): Int = if (openSince == NOT_YET) 0 else (0 until LEAVES).count { fallen(now, it) >= 1f }

    private fun leafStart(leaf: Int) = openSince + lidLength * .38f + leaf * 58f * pace

    private fun fallen(now: Float, leaf: Int) = easeInOut(progress(now, leafStart(leaf), LEAF_LENGTH * pace))

    private fun drawFallingLeaves(canvas: Canvas, now: Float, body: Float) {
        if (openSince == NOT_YET) return
        // First those on the left, from the bottom up, then those on the right
        for (i in 0 until LEAVES) fallen(now, i).let { if (it >= .5f && it < 1f) drawTurned(canvas, it, body) }
        for (i in LEAVES - 1 downTo 0) fallen(now, i).let { if (it > 0f && it < .5f) drawTurned(canvas, it, body) }
        // If the book took longer than these, there is one more for the bookmark
        if (hasBookmark && lastLeafSince > leafStart(LEAVES - 1)) {
            easeInOut(progress(now, lastLeafSince, LEAF_LENGTH * pace)).let { if (it > 0f && it < 1f) drawTurned(canvas, it, body) }
        }
    }

    /** Page after page, as long as it takes. The last one still lands when the book is ready. */
    private fun drawTurningLeaf(canvas: Canvas, now: Float, body: Float) {
        val since = now - restSince - TURN_PAUSE
        if (since < 0f) return
        val started = now - since % TURN_EVERY
        if (growSince != NOT_YET && started > growSince || lastLeafSince != NOT_YET && started > lastLeafSince) return
        val turn = easeInOut(progress(now, started, TURN_LENGTH))
        if (turn > 0f && turn < 1f) drawTurned(canvas, turn, body)
    }

    /** A leaf on its way, and its shadow on the page beside it. */
    private fun drawTurned(canvas: Canvas, turn: Float, body: Float) {
        val front = rightPage ?: return
        val back = leftPage ?: return
        placeLeaf(turn, body)
        val edge = brush.leaf.edgeX
        val isRight = edge > sheet.left
        val reach = sheet.width * .2f * if (isRight) 1f else -1f
        val end = if (isRight) min(sheet.right, edge + reach) else max(sheet.left - sheet.width, edge + reach)
        if (isRight == (end > edge)) brush.shade(canvas, edge, end, sheet.top, sheet.bottom, .26f * sin(turn * PI.toFloat()))
        // Where it lands is the page that is read, and that has lost its grey words by then
        if (isSpread && turn > .8f) brush.picturePaint.alpha = mix(1f, body, (turn - .8f) * 5f)
        brush.leaf.draw(canvas, front, back, brush.picturePaint)
        brush.picturePaint.alpha = 1f
    }

    private fun placeLeaf(turn: Float, body: Float) =
        brush.leaf.place(sheet, turn, 1.1f, .14f, brush.eye * scale, book.centerX, sheet.center.y, .75f * body)

    /** A page that lies there. */
    private fun drawLying(canvas: Canvas, picture: ImageBitmap, isLeft: Boolean, body: Float, alpha: Float) {
        placeLeaf(if (isLeft) 1f else 0f, body)
        brush.picturePaint.alpha = alpha
        brush.leaf.draw(canvas, picture, picture, brush.picturePaint)
        brush.picturePaint.alpha = 1f
    }

    private fun drawLid(canvas: Canvas, turn: Float, open: Float, dressed: Float) {
        val inside = endpaper ?: brush.cover
        val eye = brush.eye * scale
        val outside = jacket
        val rim = rim(open)
        val lid = Rect(sheet.left, sheet.top - rim, sheet.right + rim + thickness(isLeft = true) * open, sheet.bottom + rim)
        if (outside == null || dressed < 1f) {
            brush.leaf.draw(canvas, brush.cover, inside, lid, turn, 0f, 0f, eye, book.centerX, lid.center.y, brush.picturePaint)
        }
        if (outside != null && dressed > 0f) {
            brush.picturePaint.alpha = dressed
            brush.leaf.draw(canvas, outside, inside, lid, turn, 0f, 0f, eye, book.centerX, lid.center.y, brush.picturePaint)
            brush.picturePaint.alpha = 1f
        }
    }

    /** It lies in the margin of the page where the reader has stopped. Until that is there, only its end looks out below the pages. */
    private fun drawBookmark(canvas: Canvas, now: Float, turn: Float, body: Float) {
        val visible = (body * 1.6f - .6f).coerceIn(0f, 1f)
        if (visible <= 0f) return
        val isUncovered = lastLeafSince != NOT_YET && now > lastLeafSince
        val width = book.dp(9f) * scale
        val left = sheet.right - sheet.width * .068f - width / 2f
        val right = left + width
        val bottom = sheet.bottom + rim(turn * body) + book.dp(11f) * scale * turn
        val alpha = (255 * visible).toInt() shl 24
        val ribbon = (subject.ribbonColor and 0x00FFFFFF) or alpha
        val top = if (isUncovered) sheet.top else sheet.bottom
        if (isUncovered) {
            brush.shade(canvas, right, right + width * .55f, sheet.top, sheet.bottom, .3f * visible)
            brush.box(canvas, left, top, right, sheet.bottom, ribbon)
        }
        ribbonTail.rewind()
        ribbonTail.moveTo(left, sheet.bottom)
        ribbonTail.lineTo(right, sheet.bottom)
        ribbonTail.lineTo(right, bottom + width * .5f)
        ribbonTail.lineTo((left + right) / 2f, bottom)
        ribbonTail.lineTo(left, bottom + width * .5f)
        ribbonTail.close()
        brush.fill.color = Color(ribbon)
        canvas.drawPath(ribbonTail, brush.fill)
        // It is brighter along one side, and darker where the pages lie on it
        brush.box(canvas, left, top, left + width * .2f, bottom, ((0x29 * visible).toInt() shl 24) or 0x00FFFFFF)
        if (!isUncovered) brush.box(canvas, left, sheet.bottom, right, sheet.bottom + book.dp(2f) * scale, (0x50 * visible).toInt() shl 24)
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
        val right = book.width - book.dp(36f)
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
        const val LEAF_LENGTH = 340f
        const val LINES = 30
        const val SOFT_EDGE = 1.5f
        /** Who has tapped a book wants to read: from the shelf to the page all of it has to take less than half a second. */
        const val HURRY = .5f
        const val MOVE_LENGTH = 420f
        const val REST_LENGTH = 420f
        const val TURN_PAUSE = 250f
        const val TURN_LENGTH = 760f
        const val TURN_EVERY = 1250f
    }
}
