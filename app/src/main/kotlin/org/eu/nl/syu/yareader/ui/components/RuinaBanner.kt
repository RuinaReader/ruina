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

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.core.graphics.PathParser
import androidx.core.graphics.createBitmap
import androidx.core.graphics.toColorInt
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.LocalAppIcon
import org.eu.nl.syu.yareader.core.animationsEnabled
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.pow
import kotlin.math.sin

/**
 * The banner of the chosen icon: a ribbon slides out of the book, and the name is written on it while the pages get
 * their drawings. Then the ribbon goes on swaying.
 *
 * @param progress how much of the name is written, 0 to 1. Without it, it is written at once.
 * @param isCovered it waits as long as something is in front of it.
 */
@Composable
internal fun RuinaBanner(modifier: Modifier = Modifier, progress: (() -> Float)? = null, isCovered: () -> Boolean = { false }) {
    val context = LocalContext.current
    val icon = LocalAppIcon.current
    val written by rememberUpdatedState(progress)
    val covered by rememberUpdatedState(isCovered)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val moves = remember { animationsEnabled(context) }
    var width by remember { mutableIntStateOf(0) }
    var drawing by remember { mutableStateOf<BannerDrawing?>(null) }
    var time by remember { mutableFloatStateOf(if (moves) 0f else STILL) }
    var pen by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(icon, width) {
        if (width > 0) drawing = withContext(Dispatchers.Default) { BannerDrawing(context, icon, width / WIDTH) }
    }
    LaunchedEffect(drawing != null, lifecycle) {
        if (drawing == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!moves) snapshotFlow { written?.invoke()?.coerceIn(0f, 1f) ?: 1f }.collect { pen = it }
            snapshotFlow { covered() }.first { !it }
            var last = withFrameNanos { it }
            while (true) withFrameNanos { now ->
                // After a frame that took long it goes on from where it was, and does not jump
                val step = ((now - last) / 1e9f).coerceAtMost(.05f)
                last = now
                time += step
                val share = written?.invoke()?.coerceIn(0f, 1f)
                pen = when {
                    share == null -> Motion.pen(time)
                    time < Motion.FIRST_STROKE -> 0f
                    else -> pen + (share - pen) * (1 - exp(-step * 4))
                }
            }
        }
    }
    Box(
        modifier
            .aspectRatio(WIDTH / HEIGHT)
            .background(colorResource(icon.background))
            .onSizeChanged { width = it.width }
            .drawBehind { drawing?.let { banner -> drawIntoCanvas { banner.draw(it.nativeCanvas, time, pen) } } }
    )
}

// The part of the drawing that is shown: all of its width, without the empty stripes above and below
private const val WIDTH = 280f
private const val HEIGHT = 88f
private const val LEFT = -3f
private const val TOP = 11f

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
private class BannerDrawing(context: Context, icon: AppIcon, private val scale: Float) {
    private class Line(val part: String, val fill: Int?, val stroke: Int?, val width: Float, val data: String)

    /** A stroke of the pen, and which part of the time it takes. */
    private class Stroke(path: Path, val color: Int, val width: Float) {
        private val measure = PathMeasure(path, false)
        val length = measure.length
        var from = 0f
        var to = 0f
        private val done = Path()

        fun draw(canvas: Canvas, paint: Paint, pen: Float) {
            val share = ((pen - from) / (to - from)).coerceIn(0f, 1f)
            if (share == 0f) return
            done.rewind()
            measure.getSegment(0f, length * share, done, true)
            paint.color = color
            // It is put down gently
            paint.strokeWidth = width * (.35f + .65f * (share * 5).coerceAtMost(1f))
            canvas.drawPath(done, paint)
        }
    }

    private val lines = context.resources.openRawResource(icon.banner).bufferedReader().useLines { text ->
        text.filter { it.isNotBlank() }.map { line ->
            val (part, fill, stroke, width, data) = line.split('\t')
            Line(part, colorOf(fill), colorOf(stroke), width.toFloat(), data)
        }.toList()
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val letters = Paint(line).apply { strokeCap = Paint.Cap.SQUARE }
    private val picture = Paint(Paint.FILTER_BITMAP_FLAG)

    private val ribbon = paint(RIBBON_WIDTH, RIBBON_HEIGHT, RIBBON_LEFT, RIBBON_TOP) { canvas ->
        for (it in lines) if (it.part == "ribbon") canvas.draw(it, straight(it.data))
    }
    private val mark = paint(MARK_WIDTH, MARK_HEIGHT, MARK_LEFT, MARK_TOP) { canvas ->
        for (it in lines) if (it.part == "mark") canvas.draw(it, PathParser.createPathFromPathData(it.data))
    }

    // On a banner with stripes the letters have an outline, which is a layer of its own below them
    private val name = lines.filter { it.part == "name" }.map { layer ->
        val strokes = layer.data.split(Regex("(?=M)")).filter { it.isNotBlank() }.map { Stroke(straight(it), layer.stroke ?: 0, layer.width) }
        writeInTurn(ORDER.map(strokes::get))
    }
    private val curls = writeInTurn(
        lines.filter { it.part == "curl" }.map { Stroke(PathParser.createPathFromPathData(it.data), it.stroke ?: 0, it.width) }
    )
    private var written: Bitmap? = null
    private var writtenUntil = 0f

    private val corners = FloatArray((COLUMNS + 1) * 4)

    fun draw(canvas: Canvas, time: Float, pen: Float) {
        if (pen != writtenUntil && (abs(pen - writtenUntil) > .0005f || pen == 0f || pen == 1f)) write(pen)
        canvas.save()
        canvas.scale(scale, scale)
        canvas.translate(-LEFT, -TOP)
        canvas.withClip(IN_THE_BOOK, TOP, WIDTH, TOP + HEIGHT) {
            bend(this, ribbon, -Motion.hidden(time) * RIBBON_WIDTH, time)
            written?.let { bend(this, it, 0f, time) }
        }
        canvas.scale(1 / scale, 1 / scale)
        canvas.drawBitmap(mark, MARK_LEFT * scale, MARK_TOP * scale, picture)
        canvas.scale(scale, scale)
        for (it in curls) it.draw(canvas, line, pen)
        canvas.restore()
    }

    /** Draws a picture of the straight ribbon along the wave. */
    private fun bend(canvas: Canvas, picture: Bitmap, shift: Float, time: Float) {
        val height = picture.height / scale
        for (i in 0..COLUMNS) {
            val x = RIBBON_LEFT + picture.width / scale * i / COLUMNS + shift
            val y = RIBBON_TOP + Motion.height(x, time)
            corners[i * 2] = x
            corners[i * 2 + 1] = y
            corners[(COLUMNS + 1 + i) * 2] = x
            corners[(COLUMNS + 1 + i) * 2 + 1] = y + height
        }
        canvas.drawBitmapMesh(picture, COLUMNS, 1, corners, 0, null, 0, this.picture)
    }

    private fun write(pen: Float) {
        val old = written
        written = if (pen == 0f) null else paint(RIBBON_WIDTH, RIBBON_HEIGHT, RIBBON_LEFT, RIBBON_TOP) { canvas ->
            for (layer in name) for (stroke in layer) stroke.draw(canvas, letters, pen)
        }
        writtenUntil = pen
        old?.recycle()
    }

    private fun Canvas.draw(it: Line, path: Path) {
        it.fill?.let { color ->
            fill.color = color
            drawPath(path, fill)
        }
        it.stroke?.let { color ->
            line.color = color
            line.strokeWidth = it.width
            drawPath(path, line)
        }
    }

    /** One that doesn't change any more, so that it is given to the graphics chip only once. */
    private fun paint(width: Float, height: Float, left: Float, top: Float, draw: (Canvas) -> Unit): Bitmap {
        val bitmap = createBitmap(ceil(width * scale).toInt(), ceil(height * scale).toInt())
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)
        canvas.withTranslation(-left, -top) { draw(this) }
        return bitmap.copy(Bitmap.Config.ARGB_8888, false).also { bitmap.recycle() }
    }

    /** All with the same speed. The next one begins just before the last one ends. */
    private fun writeInTurn(strokes: List<Stroke>): List<Stroke> {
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
    private fun straight(data: String): Path = PathParser.createPathFromPathData(
        POINT.replace(data) { point ->
            val x = point.groupValues[1].toFloat()
            "$x,${point.groupValues[2].toFloat() - Motion.drawnHeight(x)}"
        }
    )

    private fun colorOf(text: String) = if (text == "none") null else text.toColorInt()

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
