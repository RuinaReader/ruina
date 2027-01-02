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

package org.eu.nl.syu.yareader.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.image.drawBent
import org.eu.nl.syu.yareader.image.finish
import org.eu.nl.syu.yareader.image.release
import org.eu.nl.syu.yareader.ui.theme.draw
import org.eu.nl.syu.yareader.ui.theme.gray

/**
 * The banner of the chosen icon: a ribbon slides out of the book, and the name is written on it while the pages get
 * their drawings. Then the ribbon goes on swaying. In incognito it is gray, if the marbled paper is.
 *
 * @param progress how much of the name is written, 0 to 1. Without it, it is written at once.
 * @param isCovered it waits as long as something is in front of it.
 * @param comesToRest once everything is written the ribbon sways less and less, and then nothing is drawn any more.
 * @param isStill it is finished from the start, and does not move. The other two mean nothing then.
 */
@Composable
fun RuinaBanner(
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    isCovered: () -> Boolean = { false },
    comesToRest: () -> Boolean = { false },
    isStill: Boolean = false
) {
    val icon = LocalAppIcon.current
    val isGray = LocalIncognito.current.let { it.isOn && it.isGray }
    if (isStill) {
        StillBanner(icon, isGray, modifier)
        return
    }
    val written by rememberUpdatedState(progress)
    val covered by rememberUpdatedState(isCovered)
    val rests by rememberUpdatedState(comesToRest)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val moves = remember { AppServices.current.areAnimationsOn }
    var width by remember { mutableIntStateOf(0) }
    var drawing by remember { mutableStateOf<BannerDrawing?>(null) }
    // Saved, because a list forgets what is scrolled away, and it would begin again each time it comes back
    var time by rememberSaveable(saver = MomentSaver) { mutableFloatStateOf(if (moves) 0f else STILL) }
    var pen by rememberSaveable(saver = MomentSaver) { mutableFloatStateOf(if (moves || progress != null) 0f else 1f) }
    LaunchedEffect(icon, isGray, width) {
        if (width > 0) {
            val next = withContext(Dispatchers.Default) { BannerDrawing(icon.readBanner(), width / WIDTH, isGray) }
            val previous = drawing
            drawing = next
            previous?.release()
        }
    }
    DisposableEffect(Unit) {
        onDispose {
            drawing?.release()
            drawing = null
        }
    }
    LaunchedEffect(drawing != null, lifecycle) {
        if (drawing == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!moves) snapshotFlow { written?.invoke()?.coerceIn(0f, 1f) ?: 1f }.collect { pen = it }
            snapshotFlow { covered() }.first { !it }
            var last = withFrameNanos { it }
            var pace = 1f
            while (pace > .01f) withFrameNanos { now ->
                // After a frame that took long it goes on from where it was, and does not jump
                val step = ((now - last) / 1e9f).coerceAtMost(.05f)
                last = now
                if (rests() && pen == 1f) pace *= exp(-step * 2.5f)
                time += step * pace
                val share = written?.invoke()?.coerceIn(0f, 1f)
                pen = when {
                    share == null -> Motion.pen(time)
                    time < Motion.FIRST_STROKE -> 0f
                    else -> Motion.follow(pen, share, step)
                }
            }
        }
    }
    Box(
        modifier
            .aspectRatio(WIDTH / HEIGHT)
            .onSizeChanged { width = it.width }
            .drawBehind { drawing?.run { draw(time, pen) } }
    )
}

/**
 * One picture, which is kept: who comes back to a page with it sees all of it from the first moment, also while the
 * page still moves in.
 */
@Composable
private fun StillBanner(icon: AppIcon, isGray: Boolean, modifier: Modifier) {
    var width by remember { mutableIntStateOf(0) }
    // The previous one stays until the next one is there
    var shown by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(icon, isGray, width) {
        if (width > 0) shown = StillBanners.load(StillBanners.Key(icon, isGray, width))
    }
    Box(
        modifier
            .aspectRatio(WIDTH / HEIGHT)
            .onSizeChanged { width = it.width }
            .drawBehind {
                (StillBanners.kept(StillBanners.Key(icon, isGray, size.width.roundToInt())) ?: shown)?.let { picture ->
                    drawImage(picture, dstSize = IntSize(size.width.roundToInt(), size.height.roundToInt()))
                }
            }
    )
}

/** The still banners shown last, that of a page and that of the sidebar. Only used on the main thread. */
private object StillBanners {
    data class Key(val icon: AppIcon, val isGray: Boolean, val width: Int)

    private val pictures = LinkedHashMap<Key, ImageBitmap>()

    fun kept(key: Key) = pictures[key]

    suspend fun load(key: Key): ImageBitmap = pictures[key] ?: withContext(Dispatchers.Default) {
        val drawing = BannerDrawing(key.icon.readBanner(), key.width / WIDTH, key.isGray)
        val picture = ImageBitmap(key.width, ceil(key.width * HEIGHT / WIDTH).toInt())
        picture.draw { drawing.run { draw(STILL, 1f) } }
        drawing.release()
        picture.finish()
    }.also {
        pictures[key] = it
        while (pictures.size > 2) pictures.remove(pictures.keys.first())
    }
}

// The part of the drawing that is shown: all of its width, without the empty stripes above and below
private const val WIDTH = 280f
private const val HEIGHT = 88f
private const val LEFT = -3f
private const val TOP = 11f

private val MomentSaver = Saver<MutableFloatState, Float>(save = { it.floatValue }, restore = { mutableFloatStateOf(it) })

/** A moment long after everything is written. */
private const val STILL = 1000f

/** When what happens, in seconds, and how the ribbon hangs. */
internal object Motion {
    private const val START = .25f
    private const val LENGTH = 1.8f
    private const val SWAY = 6f
    const val FIRST_STROKE = START + LENGTH * .2f

    // The wave of the ribbon as it was drawn
    private const val WAVE = 2.88f
    private const val WAVE_START = 88.4f
    private const val WAVE_TURN = (2 * PI / 150).toFloat()

    private fun soft(value: Float) = value.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    private fun share(time: Float) = (time - START) / LENGTH

    /** How much of the ribbon is still in the book. */
    fun hidden(time: Float): Float {
        val open = (share(time) / .62f).coerceIn(0f, 1f)
        return 1 - (soft(open) * .35f + (1 - (1 - open).pow(4)) * .65f)
    }

    /** How much is written, if nothing has to be waited for. */
    fun pen(time: Float): Float {
        val writing = ((share(time) - .2f) / .8f).coerceIn(0f, 1f)
        return writing * .55f + soft(writing) * .45f
    }

    /**
     * Where the pen is [step] seconds later, if it has to write up to [share]. It is never faster than a hand, also when
     * everything can be written at once, and slows down at the end.
     */
    fun follow(pen: Float, share: Float, step: Float): Float = (pen + ((share - pen) * (1 - exp(-step * 5))).coerceAtMost(step * .8f))
        .let { if (share - it in 0f..<.002f) share else it }

    /** How far the ribbon is from a straight line. At the book it is held, and it swings more while it comes out. */
    fun height(x: Float, time: Float): Float {
        val free = soft((x - 78) / 70)
        val strength = 1.35f * (1 + .9f * (1 - soft(share(time) / 1.1f)))
        val turn = (time % SWAY) / SWAY * 2 * PI.toFloat() + 1
        return drawnHeight(x) * (1 - free * 1.35f) + free * strength * WAVE * sin((x - WAVE_START) * WAVE_TURN - turn)
    }

    fun drawnHeight(x: Float) = WAVE * sin((x - WAVE_START) * WAVE_TURN)
}

/**
 * The pictures it is made of. The ribbon and the name are painted on a straight ribbon, and only bent for each frame,
 * which costs a slow device next to nothing.
 */
private class BannerDrawing(parts: List<List<String>>, private val scale: Float, isGray: Boolean) {
    private class Line(val part: String, val fill: Color?, val stroke: Color?, val width: Float, val data: String)

    /** A stroke of the pen, and which part of the time it takes. */
    private class PenStroke(path: Path, val color: Color, val width: Float, private val cap: StrokeCap) {
        private val measure = PathMeasure().apply { setPath(path, false) }
        val length = measure.length
        var from = 0f
        var to = 0f
        private val done = Path()

        fun draw(scope: DrawScope, pen: Float) {
            val share = ((pen - from) / (to - from)).coerceIn(0f, 1f)
            if (share == 0f) return
            done.rewind()
            measure.getSegment(0f, length * share, done, true)
            // It is put down gently
            scope.drawPath(done, color, style = Stroke(width * (.35f + .65f * (share * 5).coerceAtMost(1f)), cap = cap, join = StrokeJoin.Round))
        }
    }

    private val lines = parts.map { (part, fill, stroke, width, data) -> Line(part, colorOf(fill, isGray), colorOf(stroke, isGray), width.toFloat(), data) }

    private val ribbon = paint(RIBBON_WIDTH, RIBBON_HEIGHT, RIBBON_LEFT, RIBBON_TOP) {
        for (it in lines) if (it.part == "ribbon") draw(it, straight(it.data))
    }
    private val mark = paint(MARK_WIDTH, MARK_HEIGHT, MARK_LEFT, MARK_TOP) {
        for (it in lines) if (it.part == "mark") draw(it, path(it.data))
    }

    // On a banner with stripes the letters have an outline, which is a layer of its own below them
    private val name = lines.filter { it.part == "name" }.map { layer ->
        val strokes = layer.data.split(Regex("(?=M)")).filter { it.isNotBlank() }
            .map { PenStroke(straight(it), layer.stroke ?: Color.Transparent, layer.width, StrokeCap.Square) }
        writeInTurn(ORDER.map(strokes::get))
    }
    private val curls = writeInTurn(
        lines.filter { it.part == "curl" }.map { PenStroke(path(it.data), it.stroke ?: Color.Transparent, it.width, StrokeCap.Round) }
    )
    private var written: ImageBitmap? = null
    private var writtenUntil = 0f

    private val corners = FloatArray((COLUMNS + 1) * 4)

    fun DrawScope.draw(time: Float, pen: Float) {
        if (pen != writtenUntil && (abs(pen - writtenUntil) > .0005f || pen == 0f || pen == 1f)) write(pen)
        inDrawing {
            clipRect(IN_THE_BOOK, TOP, WIDTH, TOP + HEIGHT) {
                bend(ribbon, -Motion.hidden(time) * RIBBON_WIDTH, time)
                written?.let { bend(it, 0f, time) }
            }
        }
        drawImage(mark, Offset((MARK_LEFT - LEFT) * scale, (MARK_TOP - TOP) * scale))
        inDrawing { for (it in curls) it.draw(this, pen) }
    }

    private inline fun DrawScope.inDrawing(crossinline draw: DrawScope.() -> Unit) = withTransform({
        scale(scale, scale, Offset.Zero)
        translate(-LEFT, -TOP)
    }) { draw() }

    /** Draws a picture of the straight ribbon along the wave. */
    private fun DrawScope.bend(picture: ImageBitmap, shift: Float, time: Float) {
        val height = picture.height / scale
        for (i in 0..COLUMNS) {
            val x = RIBBON_LEFT + picture.width / scale * i / COLUMNS + shift
            val y = RIBBON_TOP + Motion.height(x, time)
            corners[i * 2] = x
            corners[i * 2 + 1] = y
            corners[(COLUMNS + 1 + i) * 2] = x
            corners[(COLUMNS + 1 + i) * 2 + 1] = y + height
        }
        drawBent(picture, COLUMNS, corners)
    }

    private fun write(pen: Float) {
        val old = written
        written = if (pen == 0f) null else paint(RIBBON_WIDTH, RIBBON_HEIGHT, RIBBON_LEFT, RIBBON_TOP) {
            for (layer in name) for (stroke in layer) stroke.draw(this, pen)
        }
        writtenUntil = pen
        old?.release()
    }

    fun release() {
        ribbon.release()
        mark.release()
        written?.release()
        written = null
    }

    private fun DrawScope.draw(line: Line, path: Path) {
        line.fill?.let { drawPath(path, it) }
        line.stroke?.let { drawPath(path, it, style = Stroke(line.width, cap = StrokeCap.Round, join = StrokeJoin.Round)) }
    }

    private fun paint(width: Float, height: Float, left: Float, top: Float, draw: DrawScope.() -> Unit): ImageBitmap {
        val picture = ImageBitmap(ceil(width * scale).toInt(), ceil(height * scale).toInt())
        picture.draw { scale(scale, scale, Offset.Zero) { translate(-left, -top) { draw() } } }
        return picture.finish()
    }

    /** All with the same speed. The next one begins just before the last one ends. */
    private fun writeInTurn(strokes: List<PenStroke>): List<PenStroke> {
        var at = 0f
        for (stroke in strokes) {
            stroke.from = at
            stroke.to = at + stroke.length
            at += stroke.length * .86f
        }
        val end = strokes.last().to
        for (stroke in strokes) {
            stroke.from /= end
            stroke.to /= end
        }
        return strokes
    }

    /** What was drawn on the wave, as it is on a straight ribbon. */
    private fun straight(data: String): Path = path(
        POINT.replace(data) { point ->
            val x = point.groupValues[1].toFloat()
            "$x,${point.groupValues[2].toFloat() - Motion.drawnHeight(x)}"
        }
    )

    private fun path(data: String) = PathParser().parsePathString(data).toPath()

    private fun colorOf(text: String, isGray: Boolean): Color? {
        if (text == "none") return null
        val color = Color(text.removePrefix("#").toLong(16) or 0xFF000000)
        return if (isGray) color.gray() else color
    }

    private companion object {
        // Where the ribbon is when it is straight, and the book with the star and the corner
        const val RIBBON_LEFT = 60f
        const val RIBBON_TOP = 36f
        const val RIBBON_WIDTH = 200f
        const val RIBBON_HEIGHT = 43f
        const val MARK_LEFT = 14f
        const val MARK_TOP = 21f
        const val MARK_WIDTH = 82f
        const val MARK_HEIGHT = 70f

        /** Left of this the ribbon is behind the pages. */
        const val IN_THE_BOOK = 72f
        const val COLUMNS = 40
        val POINT = Regex("""(-?[\d.]+),(-?[\d.]+)""")

        /** The strokes of the letters as a hand makes them: the slope of the N before its second stem. */
        val ORDER = listOf(0, 1, 2, 3, 4, 5, 7, 6, 8, 9)
    }
}
