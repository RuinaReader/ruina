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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.PaintingStyle
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.rotate
import androidx.compose.ui.graphics.scale
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import org.eu.nl.syu.yareader.AppIcon

/**
 * The very first start: the book of the icon is still whole. A corner breaks off its page and turns to gold, the
 * corner breaks into pieces, and between the pieces is the way into the app.
 *
 * All places are those in the drawing of the icon.
 *
 * @param bannerFile the banner of [AppIcon.DEFAULT]. It has to be read without waiting: this is on the screen before anything else.
 * @param beginsWithClosedBook the closed book is on the screen already, and goes.
 */
class FirstStartScene(
    pictures: OpeningPictures,
    private val book: ClosedBook,
    private val signals: OpeningSignals,
    bannerFile: String,
    private val beginsWithClosedBook: Boolean = false
) : OpeningScene {
    private class Shard(val path: Path, val x: Float, val y: Float, val turn: Float, val speed: Float)

    private class Crumb(val path: Path, val x: Float, val y: Float, val fall: Float, val turn: Float)

    private val brush = BookBrush(pictures, book)
    private val fill = Paint()
    private val line = Paint().apply {
        style = PaintingStyle.Stroke
        strokeCap = StrokeCap.Round
        strokeJoin = StrokeJoin.Round
    }

    // The parts of the drawing, in the order in which it is painted
    private val drawing = AppIcon.partsOf(bannerFile)
    private val solid = drawing.filter { it[0] == "mark" && it[2] == "none" }
    private val paper = solid[0][1].let(::colorOf)
    private val goldSide = solid[3][1].let(::colorOf)
    private val gold = solid[4][1].let(::colorOf)
    private val brokenLeft = path(solid[0][4])
    private val brokenRight = path(solid[1][4])
    private val underline = path(solid[2][4])
    private val pen = measureOf(path(UNDERLINE))
    private val star = solid.drop(5).map { path(it[4]) to it[1].let(::colorOf) }
    private val edges = drawing.filter { it[0] == "mark" && it[1] == "none" }
    private val pageEdges = edges.take(2).map { path(it[4]) }
    private val ink = edges[0][2].let(::colorOf)
    private val goldInk = edges[2][2].let(::colorOf)
    private val goldEdge = path(edges[2][4])
    private val curls = drawing.filter { it[0] == "curl" }.map { measureOf(path(it[4])) }

    private val wholeRight = path(WHOLE_RIGHT)
    private val wholeLeft = path(WHOLE_LEFT)
    private val wholeEdges = listOf(path(WHOLE_RIGHT_EDGE), path(WHOLE_LEFT_EDGE))
    private val tears = listOf(measureOf(path(TEAR_RIGHT)), measureOf(path(TEAR_LEFT)))
    private val crumbs = CRUMBS.mapIndexed { i, data ->
        val path = path(data)
        val middle = path.getBounds().center
        Crumb(path, middle.x, middle.y, 1 + i * .23f, if (i % 2 == 0) -70f else 95f)
    }

    /** The corner in the page, and where it is in the finished drawing. */
    private val cornerInPage = numbers(CORNER_IN_PAGE)
    private val cornerInIcon = numbers(solid[4][4])
    private val corner = Path()
    private val part = Path()
    private val piece = path(solid[4][4])

    private val unit = min(book.width * .7f, book.height * .42f) / 74
    private val farthest = scaleToFill()

    @Volatile
    private var shards: List<Shard>? = null
    private var exitStart = -1f
    private var cutStart = -1f

    override fun prepare() {
        shards = breakUp()
    }

    override fun draw(canvas: Canvas, now: Float): Boolean {
        val shards = shards
        val mayLeave = signals.ready && shards != null
        if (exitStart < 0 && mayLeave && now >= FINISHED) {
            exitStart = now
        }
        if (cutStart < 0 && mayLeave && signals.skip) {
            cutStart = now
            signals.leaving = true
        }
        val cut = if (cutStart < 0) 0f else progress(now, cutStart, 200f)
        val exit = if (exitStart < 0) 0f else progress(now, exitStart, EXIT)
        if (cut >= 1 || exit >= 1) return false

        val apart = progress(exit, APART, 1 - APART)
        if (apart > 0) signals.leaving = true
        // Faster and faster, until it is through
        val move = exit.pow(1.45f)
        // It comes from the icon that the system shows at the start
        val grown = easeInOut(progress(now, APPEAR, 560f))
        val size = mix(book.dp(LAUNCH_UNIT), unit, grown)
        val scale = size * exp(ln(farthest / unit) * move)
        if (cut > 0) canvas.saveLayer(Rect(0f, 0f, book.width.toFloat(), book.height.toFloat()), Paint().apply { alpha = 1 - cut })
        brush.desk(canvas, brush.deskColor, DESK_LIGHT, .45f * easeInOut(progress(now, 200f, 900f)))
        if (beginsWithClosedBook) drawClosedBook(canvas, 1 - progress(now, OpeningSignals.LAUNCH_WINDOW, 320f))
        canvas.saved {
            // To the corner, which comes to the middle of the screen
            translate(
                mix(book.centerX + (HIT_X - MIDDLE_X) * size, book.centerX, move),
                mix(book.centerY + (HIT_Y - MIDDLE_Y) * size + book.dp(LAUNCH_LOWER) * (1 - grown), book.centerY, move)
            )
            scale(scale, scale)
            // It gives way under the crack, and jumps when it breaks
            val calm = 1 - easeOut(progress(now, BREAK, 140f))
            val shake = progress(now, CRACK, CRACKED - CRACK) * calm
            if (shake > 0) rotate(sin(now * .09f) * .9f * shake, MIDDLE_X - HIT_X, MIDDLE_Y - HIT_Y)
            if (now >= BREAK && calm > 0) scale(1 + .04f * calm, 1 + .04f * calm, MIDDLE_X - HIT_X, MIDDLE_Y - HIT_Y)
            translate(-HIT_X, -HIT_Y)
            drawBook(this, now)
            if (exit > 0 && shards != null) drawShards(this, shards, exit, apart) else drawCorner(this, now)
        }
        if (cut > 0) canvas.restore()
        return true
    }

    /** What the launch window shows before Android 12. */
    private fun drawClosedBook(canvas: Canvas, alpha: Float) {
        if (alpha <= 0) return
        val target = Rect(Offset(book.centerX - book.bookWidth / 2, book.centerY - book.bookHeight / 2), Size(book.bookWidth, book.bookHeight))
        canvas.faded(book, alpha) {
            brush.shadow(this, target.left, target.top, target.right, target.bottom)
            val depth = book.depth
            brush.box(this, target.left, target.top + depth, target.right + depth, target.bottom + depth, brush.boardColor)
            brush.box(this, target.left, target.top + depth / 2, target.right + depth / 2, target.bottom + depth / 2, brush.paperEdgeColor)
            brush.picture(this, brush.cover, target)
        }
    }

    private fun drawBook(canvas: Canvas, now: Float) {
        val there = progress(now, APPEAR, 220f)
        val broken = now >= BREAK
        fill.color = Color(paper)
        fill.alpha = there
        canvas.drawPath(if (broken) brokenLeft else wholeLeft, fill)
        canvas.drawPath(if (broken) brokenRight else wholeRight, fill)

        line.color = Color(ink)
        line.strokeWidth = .55f
        line.alpha = there
        if (broken) {
            for (edge in pageEdges) canvas.drawPath(edge, line)
        } else {
            for (edge in wholeEdges) canvas.drawPath(edge, line)
        }
        line.alpha = 1f
        line.strokeWidth = 1.35f
        val written = progress(now, CURLS, 700f)
        for ((i, curl) in curls.withIndex()) {
            // The small one of a page begins when the pen of the large one is past it
            val share = easeOut(if (i % 2 == 0) progress(written, 0f, .85f) else progress(written, .3f, .7f))
            drawPart(canvas, curl, 0f, share)
        }

        if (!broken) {
            // Slowly at first. Then it holds for a moment, before it gives way
            val crack = progress(now, CRACK, CRACKED - CRACK)
            line.color = Color(brush.deskColor)
            line.strokeWidth = .35f + .7f * crack
            for (tear in tears) drawPart(canvas, tear, 0f, crack * crack)
        } else {
            drawCrumbs(canvas, now)
            drawStar(canvas, progress(now, BREAK + 140, 340f))
            drawUnderline(canvas, easeOut(progress(now, BREAK + 240, 380f)))
        }
    }

    private fun drawPart(canvas: Canvas, measure: PathMeasure, from: Float, to: Float) {
        if (to <= from) return
        part.rewind()
        measure.getSegment(measure.length * from, measure.length * to, part, true)
        canvas.drawPath(part, line)
    }

    /** What was between the page and the star falls off. */
    private fun drawCrumbs(canvas: Canvas, now: Float) {
        val seconds = (now - BREAK) / 1000
        val alpha = 1 - progress(seconds, .18f, .3f)
        if (alpha <= 0) return
        fill.color = Color(paper)
        fill.alpha = alpha
        for (crumb in crumbs) canvas.saved {
            translate(-1.1f - 14 * seconds * crumb.fall, .9f - 6 * seconds + 70 * seconds * seconds * crumb.fall)
            rotate(crumb.turn * seconds, crumb.x, crumb.y)
            drawPath(crumb.path, fill)
        }
        fill.alpha = 1f
    }

    private fun drawStar(canvas: Canvas, share: Float) {
        if (share <= 0) return
        // A little too large at first
        val size = 1 + 2.4f * (share - 1) * (share - 1) * (share - 1) + 1.4f * (share - 1) * (share - 1)
        canvas.saved {
            rotate(-50 * (1 - easeOut(share)), STAR_X, STAR_Y)
            scale(size, size, STAR_X, STAR_Y)
            for ((path, color) in star) {
                fill.color = Color(color)
                drawPath(path, fill)
            }
        }
    }

    /** The cover under the pages runs from the star to the other side. */
    private fun drawUnderline(canvas: Canvas, share: Float) {
        if (share <= 0) return
        fill.color = Color(paper)
        if (share >= 1) return canvas.drawPath(underline, fill)
        part.rewind()
        pen.getSegment(0f, pen.length * share, part, true)
        line.strokeWidth = 7f
        // As far as the pen is
        val bounds = Rect(0f, 0f, 108f, 108f)
        line.color = Color.Black
        canvas.saveLayer(bounds, Paint())
        canvas.drawPath(underline, fill)
        canvas.saveLayer(bounds, Paint().apply { blendMode = BlendMode.DstIn })
        canvas.drawPath(part, line)
        canvas.restore()
        canvas.restore()
    }

    /** The corner comes off the page, and gets its place, its shape and its color on the way. */
    private fun drawCorner(canvas: Canvas, now: Float) {
        if (now < BREAK) return
        // It is off with the first frame, or the page would look whole again for a moment
        val way = progress(now, BREAK - 45, 450f)
        val back = way - 1
        val moved = 1 + 2.6f * back * back * back + 1.6f * back * back
        val golden = easeInOut(progress(way, .05f, .6f))
        shape(corner, moved)
        canvas.saved {
            rotate(-9 * sin(way * PI.toFloat()), HIT_X, HIT_Y)
            fill.color = Color(goldSide)
            // Its side grows out from under it
            saved {
                translate(SIDE_X * golden, SIDE_Y * golden)
                drawPath(corner, fill)
            }
            fill.color = Color(blend(paper, gold, golden))
            drawPath(corner, fill)
            line.color = Color(goldInk)
            line.strokeWidth = .6f
            line.alpha = progress(way, .7f, .3f)
            drawPath(goldEdge, line)
            line.alpha = 1f
        }
    }

    private fun shape(path: Path, share: Float) {
        fun at(i: Int) = mix(cornerInPage[i], cornerInIcon[i], share)
        path.rewind()
        path.moveTo(at(0), at(1))
        for (i in 2 until cornerInIcon.size step 6) path.cubicTo(at(i), at(i + 1), at(i + 2), at(i + 3), at(i + 4), at(i + 5))
        path.close()
    }

    private fun drawShards(canvas: Canvas, shards: List<Shard>, exit: Float, apart: Float) {
        if (apart > 0) {
            // Where the corner was, the app can be seen. The hole grows, so that it is all there is before the last piece is gone
            val hole = 1 + 1.4f * apart * apart
            canvas.saved {
                scale(hole, hole, HIT_X, HIT_Y)
                drawPath(piece, brush.punch)
            }
        }
        val away = apart * apart * .6f + apart * .25f
        if (apart <= 0) {
            fill.color = Color(goldSide)
            canvas.saved {
                translate(SIDE_X, SIDE_Y)
                drawPath(piece, fill)
            }
            fill.color = Color(gold)
            canvas.drawPath(piece, fill)
            line.color = Color(goldInk)
            line.strokeWidth = .6f
            // The pieces don't have it any more
            line.alpha = (1 - progress(exit, APART - .16f, .16f))
            canvas.drawPath(goldEdge, line)
            line.alpha = 1f
            // The cracks run from the place where it was hit
            val reach = easeInOut(progress(exit, SPLIT, APART - SPLIT)) * 17
            line.color = Color(goldSide)
            line.strokeWidth = mix(.12f, CRACK_WIDTH, progress(exit, SPLIT, APART - SPLIT))
            part.rewind()
            part.addOval(Rect(Offset(HIT_X, HIT_Y), reach))
            if (reach > 0) canvas.saved {
                clipPath(part)
                for (shard in shards) drawPath(shard.path, line)
            }
            return
        }
        // At first they look just like the corner with its cracks: the sides lie under all of them, and the lines fade
        val side = mix(1f, .6f, min(1f, apart * 3))
        fill.color = Color(goldSide)
        for (shard in shards) canvas.saved {
            place(shard, away)
            translate(SIDE_X * side, SIDE_Y * side)
            drawPath(shard.path, fill)
        }
        fill.color = Color(gold)
        line.color = Color(goldSide)
        line.strokeWidth = CRACK_WIDTH
        line.alpha = (1 - min(1f, apart * 3))
        for (shard in shards) canvas.saved {
            place(shard, away)
            drawPath(shard.path, fill)
            if (line.alpha > 0) drawPath(shard.path, line)
        }
        line.alpha = 1f
    }

    /** Toward the reader and out of the way, the ones in the middle faster. */
    private fun Canvas.place(shard: Shard, away: Float) {
        val dx = shard.x - HIT_X
        val dy = shard.y - HIT_Y
        val far = hypot(dx, dy).coerceAtLeast(.1f)
        val way = away * shard.speed
        translate(shard.x + dx / far * way * 7 + dx * way * .7f, shard.y + dy / far * way * 7 + dy * way * .7f)
        rotate(shard.turn * way)
        val size = 1 + way * .5f
        // It tumbles: from the side it is narrow
        scale(size * abs(cos(way * 1.1f)).coerceAtLeast(.2f), size)
        translate(-shard.x, -shard.y)
    }

    /** The corner in pieces: each has the part of it that is nearest to its own middle. */
    private fun breakUp(): List<Shard> {
        val middles = RINGS.flatMapIndexed { ring, (count, radius) ->
            List(count) { i ->
                val wobble = sin(i * 2.4f + ring * 1.7f)
                val angle = (i + .28f * wobble) / count * 2 * PI.toFloat() + ring * .5f
                val distance = radius * (1 + .16f * cos(i * 3.1f + ring))
                floatArrayOf(HIT_X + distance * cos(angle), HIT_Y + distance * sin(angle))
            }
        }
        return middles.mapIndexedNotNull { i, middle ->
            val cell = Path().apply { addPath(piece) }
            for (other in middles) if (other !== middle) cell.op(cell, nearer(middle, other), PathOperation.Intersect)
            if (cell.isEmpty) return@mapIndexedNotNull null
            val center = cell.getBounds().center
            val near = 1 - hypot(middle[0] - HIT_X, middle[1] - HIT_Y) / 16
            Shard(cell, center.x, center.y, (if (i % 2 == 0) 38f else -46f) * (1 + .4f * sin(i * 1.9f)), 1 + .5f * near)
        }
    }

    /** Everything that is nearer to [point] than to [other]. */
    private fun nearer(point: FloatArray, other: FloatArray): Path {
        val x = (point[0] + other[0]) / 2
        val y = (point[1] + other[1]) / 2
        val length = hypot(point[0] - other[0], point[1] - other[1])
        val nx = (point[0] - other[0]) / length * FAR
        val ny = (point[1] - other[1]) / length * FAR
        return Path().apply {
            moveTo(x - ny, y + nx)
            lineTo(x + ny, y - nx)
            lineTo(x + ny + nx, y - nx + ny)
            lineTo(x - ny + nx, y + nx + ny)
            close()
        }
    }

    /** How large the corner has to be until nothing but it is on the screen. */
    private fun scaleToFill(): Float {
        val measure = measureOf(piece)
        var scale = unit
        for (i in 0 until 200) {
            val at = measure.getPosition(measure.length * i / 200)
            val x = book.width / 2f / abs(at.x - HIT_X).coerceAtLeast(.01f)
            val y = book.height / 2f / abs(at.y - HIT_Y).coerceAtLeast(.01f)
            scale = max(scale, min(x, y))
        }
        return scale * 1.05f
    }

    private companion object {
        // When what happens, in milliseconds
        const val APPEAR = OpeningSignals.LAUNCH_WINDOW
        const val CURLS = 520f
        const val CRACK = 1250f
        const val CRACKED = 1530f
        const val BREAK = 1600f
        const val FINISHED = 2670f
        const val EXIT = 1700f

        // The parts of the way to the corner after which it begins to crack, and falls apart
        const val SPLIT = .2f
        const val APART = .56f
        const val CRACK_WIDTH = .28f

        // How large the icon of the system is, for one unit of the drawing, and how far below the middle, in dp
        const val LAUNCH_UNIT = 2f
        const val LAUNCH_LOWER = 4.5f

        const val DESK_LIGHT = 0xFF2A4384.toInt()

        // The middle of the drawing, the star, and the place in the corner to which the way leads
        const val MIDDLE_X = 54.5f
        const val MIDDLE_Y = 56f
        const val STAR_X = 28f
        const val STAR_Y = 71.4f
        const val HIT_X = 84f
        const val HIT_Y = 34.6f

        /** From the front of the corner to its side. */
        const val SIDE_X = -1.1f
        const val SIDE_Y = 1.5f

        /** The pieces around that place: how many, and how far away. */
        val RINGS = listOf(5 to 3.2f, 9 to 8.6f)
        const val FAR = 60f

        // The pages as they were before they broke
        const val WHOLE_RIGHT = "M57.07,36.1 C62.66,30.89 73.03,29.07 84.7,31.48 C86.14,31.77 87,33.12 87,34.59 L87,65.85 " +
            "C87,67.48 85.27,68.57 83.67,68.27 C74.89,66.64 66.92,67.42 61.29,70.21 C59.13,71.29 55.4,69.65 55.4,67.23 L55.4,40.4 " +
            "C55.4,38.78 55.89,37.22 57.07,36.1 Z"
        const val WHOLE_LEFT = "M50.93,36.1 C45.34,30.89 34.97,29.07 23.3,31.48 C21.86,31.77 21,33.12 21,34.59 L21,65.85 " +
            "C21,67.48 22.73,68.57 24.33,68.27 C33.11,66.64 41.08,67.42 46.71,70.21 C48.87,71.29 52.6,69.65 52.6,67.23 L52.6,40.4 " +
            "C52.6,38.78 52.11,37.22 50.93,36.1 Z"
        const val WHOLE_RIGHT_EDGE = "M58.31,37.41 C63.6,32.6 73.2,31 84.2,33.2 C84.9,33.35 85.2,33.9 85.2,34.6 L85.2,65.6 " +
            "C85.2,66.3 84.7,66.6 84.1,66.5 C75.2,64.9 67,65.6 60.6,68.55 C59.2,69.2 57.2,68.3 57.2,67.1 L57.2,40.4 " +
            "C57.2,39.2 57.5,38.2 58.31,37.41 Z"
        const val WHOLE_LEFT_EDGE = "M49.69,37.41 C44.4,32.6 34.8,31 23.8,33.2 C23.1,33.35 22.8,33.9 22.8,34.6 L22.8,65.6 " +
            "C22.8,66.3 23.3,66.6 23.9,66.5 C32.8,64.9 41,65.6 47.4,68.55 C48.8,69.2 50.8,68.3 50.8,67.1 L50.8,40.4 " +
            "C50.8,39.2 50.5,38.2 49.69,37.41 Z"

        /** With the same lines as the corner in the drawing, so that one can turn into the other. */
        const val CORNER_IN_PAGE = "M64.8,31.83 C70.29,30.13 77.23,29.94 84.7,31.48 C86.14,31.77 87,33.12 87,34.59 " +
            "C87,41.6 87,48.6 87,56.4 C86.8,55 86.3,53.9 85.6,52.94 C83.88,50.4 82.16,47.86 80.44,45.32 " +
            "C79.55,44.01 78.09,43.12 76.52,42.98 C75.92,42.93 75.32,42.88 74.72,42.82 C73.17,42.69 71.82,41.79 71.16,40.39 " +
            "C70.09,38.1 69.02,35.82 67.95,33.53 C67.33,32.4 66.2,31.7 64.8,31.83 Z"

        // Where they break, from the side on which it begins
        const val TEAR_RIGHT = "M66.6,30.6 C67.2,31.6 67.6,32.7 67.95,33.53 L71.16,40.39 C71.82,41.79 73.17,42.69 74.72,42.82 L76.52,42.98 " +
            "C78.09,43.12 79.55,44.01 80.44,45.32 L85.6,52.94 C86.3,53.9 86.9,55.2 87.6,57.2"
        const val TEAR_LEFT = "M20.4,51 C21,53.6 21.6,55.2 22.66,56.41 L27.28,61.74 C28.31,62.92 29.84,63.51 31.41,63.37 L37.35,62.83 " +
            "C38.82,62.69 40.18,63.58 40.71,64.96 L41.18,66.17 C41.75,67.64 43,68.71 44.47,69.25 L47.5,70.9"

        /** Along the middle of the line under the pages. */
        const val UNDERLINE = "M36,73.9 C43.4,74.6 48.5,76.9 51.7,80.8 C52.9,82.4 55,82.4 56.2,80.8 C61.8,73.9 72.5,72.2 86.5,75.2"
        val CRUMBS = listOf(
            "M21,53 L22.7,56.4 L27.3,61.7 L25.8,68 L22.6,68 L21,66 Z",
            "M27.6,62 L31.4,63.4 L35.6,63 L34.6,67 L26.3,68 Z",
            "M36,63 L38.6,63 L40.7,65 L41.8,67.2 L44.4,69.3 L40,68 L35,67 Z"
        )

        fun path(data: String): Path = PathParser().parsePathString(data).toPath()

        fun measureOf(path: Path) = PathMeasure().apply { setPath(path, false) }

        fun colorOf(text: String): Int = 0xFF000000.toInt() or text.removePrefix("#").toInt(16)

        fun numbers(data: String): FloatArray = Regex("""-?[\d.]+""").findAll(data).map { it.value.toFloat() }.toList().toFloatArray()

        fun blend(from: Int, to: Int, share: Float): Int {
            fun channel(shift: Int) = mix((from shr shift and 255).toFloat(), (to shr shift and 255).toFloat(), share).toInt() shl shift
            return 0xFF000000.toInt() or channel(16) or channel(8) or channel(0)
        }
    }
}
