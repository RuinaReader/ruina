/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.desktop.window

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import java.lang.foreign.MemorySegment
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import org.eu.nl.syu.yareader.animation.PaperTurn
import org.eu.nl.syu.yareader.core.BackgroundThread
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.Utils
import org.eu.nl.syu.yareader.engine.PixelAllocator
import org.eu.nl.syu.yareader.engine.PixelTarget
import org.eu.nl.syu.yareader.image.BufferTarget
import org.eu.nl.syu.yareader.reader.PageImage
import org.eu.nl.syu.yareader.reader.PageImages
import org.eu.nl.syu.yareader.reader.PageMotion
import org.eu.nl.syu.yareader.reader.PageSurface
import org.eu.nl.syu.yareader.reader.ReaderCommand
import org.eu.nl.syu.yareader.reader.ReaderSession
import org.eu.nl.syu.yareader.reader.TextSelection
import org.eu.nl.syu.yareader.settings.PageAnimationType
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Paint
import org.jetbrains.skia.Rect

/**
 * Shows the pages of a book in the window, each pixel as the engine has drawn it.
 *
 * @param animation how pages are turned
 */
class BookPage(private val animation: () -> PageAnimationType) : PageSurface {
    /** Has to be there before the page is shown. */
    lateinit var session: ReaderSession

    /** A picture of its own: the engine draws the next page while this one is still shown. */
    private class Picture(val image: Image) {
        fun close() {
            if (!image.isClosed) image.close()
        }
    }

    /** @param way how far it goes, in pixels. In a book without pages that is less at its ends */
    private class Turn(val from: Picture, val to: Picture, val direction: Int, val way: Int, val kind: PageAnimationType, isSpread: Boolean) {
        val paper = PaperTurn(to.image.width, isSpread)
    }

    /** The memory of pages that aren't needed any more: that of a large window is too much to be thrown away with each page. */
    private val spare = ArrayDeque<BufferTarget>()

    val allocator = PixelAllocator { width, height ->
        val used = synchronized(spare) {
            val iterator = spare.iterator()
            while (iterator.hasNext()) {
                val buffer = iterator.next()
                if (buffer.width != width || buffer.height != height) {
                    iterator.remove()
                    buffer.close()
                }
            }
            spare.removeFirstOrNull()
        }
        used ?: BufferTarget.owned(width, height)
    }

    fun release(pixels: PixelTarget) {
        val target = pixels as BufferTarget
        val kept = synchronized(spare) {
            if (!isCleared && spare.size < MOST_SPARE) {
                spare += target
                true
            } else false
        }
        if (!kept) target.close()
    }

    private val lock = Any()

    @Volatile
    override var width = 0
        private set

    @Volatile
    override var height = 0
        private set

    /** The window is the one that is used. */
    @Volatile
    override var isInFront = true
    override val isSteady get() = true

    @Volatile
    override var isTurning = false
        private set

    private var shown by mutableStateOf<Picture?>(null)

    /** There is a page to be seen. */
    val hasPage: Boolean get() = shown != null

    private var turn by mutableStateOf<Turn?>(null)
    private var turnedBy by mutableStateOf(0)

    private val turns = Channel<Int>(MOST_TURNS)

    override fun unlessTurning(work: () -> Unit): Boolean = synchronized(lock) {
        if (isTurning) return false
        work()
        true
    }

    override fun stopTurning() = synchronized(lock) { isTurning = false }

    override fun show(images: PageImages) {
        val picture = images.use { it?.let(::pictureOf) } ?: return
        val selected = session.selection.marked
        TaskQueues.main.post {
            if (isCleared) picture.close()
            else {
                replace(picture)
                marked = selected
            }
        }
    }

    override fun showSelection() {
        val selected = session.selection.marked
        TaskQueues.main.post { marked = selected }
    }

    private var marked by mutableStateOf<TextSelection.Marked?>(null)

    /** On the thread of the engine, so that nobody draws into the pixels in the meantime. */
    private fun pictureOf(page: PageImage) = Picture(imageOf(page.pixels as BufferTarget))

    private fun replace(picture: Picture) {
        shown?.close()
        shown = picture
    }

    /** No picture can be shown after this. */
    fun clear() {
        isCleared = true
        stopTurning()
        turn?.from?.close()
        turn = null
        shown?.close()
        shown = null
        synchronized(spare) {
            while (spare.isNotEmpty()) spare.removeFirst().close()
        }
    }

    /** @param direction 1 for the next page, -1 for the one before */
    fun turnTo(direction: Int) {
        turns.trySend(direction)
    }

    /** Who wants the next page before this one has come to rest gets the others at once, until there is a pause. */
    private suspend fun workOffTurns() {
        var lastInHurry = Long.MIN_VALUE / 2
        for (direction in turns) {
            val isInHurry = Utils.uptime() - lastInHurry < HURRY_MILLIS
            val isInterrupted = turn(direction, isInHurry)
            if (isInHurry || isInterrupted) lastInHurry = Utils.uptime()
        }
    }

    /** @return whether the user wanted the next one before this was at its end */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun turn(direction: Int, isInHurry: Boolean): Boolean {
        val command = if (direction > 0) ReaderCommand.DCMD_PAGEDOWN else ReaderCommand.DCMD_PAGEUP
        val kind = animation()
        val prepared = if (isInHurry || kind == PageAnimationType.None) null else prepare(direction, kind)
        if (prepared == null) {
            session.run(command, 1)
            return false
        }
        turnedBy = 0
        turn = prepared
        replace(prepared.to)
        try {
            val motion = PageMotion(prepared.way)
            motion.start(isForward = true, speed = prepared.way / if (prepared.kind == PageAnimationType.Paper) PAPER_MILLIS else TURN_MILLIS)
            var last = withFrameNanos { it }
            while (!motion.isDone && isTurning && turns.isEmpty) {
                val now = withFrameNanos { it }
                motion.advance((now - last) / 1_000_000)
                last = now
                turnedBy = motion.position
            }
            // If something else has moved the page in the meantime, that counts
            if (isTurning) {
                if (session.images.isPageMode) session.run(command, 1) else session.run(ReaderCommand.DCMD_SCROLL_BY, direction * prepared.way)
            }
        } finally {
            turn = null
            prepared.from.close()
            // After the command, or at once if the page is left
            BackgroundThread.postBackground(::stopTurning)
        }
        return !turns.isEmpty
    }

    /** @return null if there is nothing that could move, so the page has to be drawn at once */
    private suspend fun prepare(direction: Int, kind: PageAnimationType): Turn? = BackgroundThread.await {
        val images = session.images
        if (!session.isOpen || images.width != width || images.height != height) return@await null
        val from = images.prepare(0) ?: return@await null
        val isPageMode = from.position.pageMode != 0
        val to = images.prepare(if (isPageMode) direction else direction * height)?.takeIf { it !== from && it.isCompatible(from) && it.position != from.position } ?: return@await null
        val way = when {
            !isPageMode -> abs(to.position.y - from.position.y).coerceAtMost(height)
            kind == PageAnimationType.VertSlide -> height
            else -> width
        }
        val fromPicture = pictureOf(from)
        val toPicture = pictureOf(to)
        synchronized(lock) { isTurning = true }
        Turn(fromPicture, toPicture, direction, way, if (isPageMode) kind else PageAnimationType.VertSlide, isSpread = from.position.pageMode == 2)
    }

    /**
     * @param paper what is seen as long as there is no page
     * @param onMeasured the first size is known, so the book can be laid out for it
     */
    @Composable
    fun Content(paper: Color, modifier: Modifier = Modifier, onMeasured: () -> Unit) {
        var size by remember { mutableStateOf(IntSize.Zero) }
        LaunchedEffect(size) {
            if (size == IntSize.Zero) return@LaunchedEffect
            if (!isMeasured) {
                isMeasured = true
                onMeasured()
                return@LaunchedEffect
            }
            // The edge of the window is still being dragged
            delay(REST_MILLIS)
            session.resize(size.width, size.height)
        }
        LaunchedEffect(Unit) { workOffTurns() }
        Canvas(
            modifier.clipToBounds().onSizeChanged {
                width = it.width
                height = it.height
                size = it
            }
        ) {
            val turning = turn
            if (turning == null) {
                drawRect(shown?.let { Color(session.backgroundColor).copy(alpha = 1f) } ?: paper)
                shown?.let {
                    draw(it, 0)
                    marked?.let { selected -> drawSelection(it, selected) }
                }
            } else {
                val side = if (turning.direction > 0) 1 else -1
                when (turning.kind) {
                    PageAnimationType.Paper -> drawPaper(turning)
                    PageAnimationType.VertSlide -> {
                        draw(turning.from, 0, -side * turnedBy)
                        draw(turning.to, 0, side * (turning.way - turnedBy))
                    }
                    else -> {
                        draw(turning.from, -side * turnedBy)
                        draw(turning.to, side * (turning.way - turnedBy))
                    }
                }
            }
        }
    }

    private var isMeasured = false
    @Volatile
    private var isCleared = false

    /** Never scaled. While the window gets another size, the page stays in the middle. */
    private fun DrawScope.draw(picture: Picture, left: Int, top: Int = 0) {
        val image = picture.image
        if (image.isClosed) return
        val x = ((size.width - image.width) / 2).roundToInt() + left
        val y = ((size.height - image.height) / 2).roundToInt() + top
        drawIntoCanvas { it.nativeCanvas.drawImage(image, x.toFloat(), y.toFloat()) }
    }

    private fun DrawScope.drawSelection(picture: Picture, selected: TextSelection.Marked) {
        val tint = session.selectionTint
        val x = ((size.width - picture.image.width) / 2).roundToInt().toFloat()
        val y = ((size.height - picture.image.height) / 2).roundToInt().toFloat()
        selected.forEachLine { left, top, right, bottom ->
            drawRect(
                Color(tint.color), Offset(x + left, y + top), Size((right - left).toFloat(), (bottom - top).toFloat()),
                blendMode = if (tint.isLight) BlendMode.Screen else BlendMode.Multiply
            )
        }
    }

    private fun DrawScope.drawPaper(turning: Turn) {
        val isForward = turning.direction > 0
        val turned = (if (isForward) turning.from else turning.to).image
        val below = (if (isForward) turning.to else turning.from).image
        if (turned.isClosed || below.isClosed) return
        val x = ((size.width - turned.width) / 2).roundToInt().toFloat()
        val y = ((size.height - turned.height) / 2).roundToInt().toFloat()
        val height = turned.height.toFloat()
        val canvas = drawContext.canvas.nativeCanvas
        Paint().use { shade ->
            turning.paper.draw(object : PaperTurn.Sheets {
                override fun part(isTurned: Boolean, left: Int, right: Int, toLeft: Int, toRight: Int) {
                    val from = Rect.makeLTRB(left.toFloat(), 0f, right.toFloat(), height)
                    canvas.drawImageRect(if (isTurned) turned else below, from, Rect.makeLTRB(x + toLeft, y, x + toRight, y + height))
                }

                override fun shade(left: Int, right: Int, alpha: Int, isLight: Boolean) {
                    shade.color = (alpha shl 24) or if (isLight) 0xFFFFFF else 0
                    canvas.drawRect(Rect.makeLTRB(x + left, y, x + right, y + height), shade)
                }
            }, edge = if (isForward) turned.width - turnedBy else turnedBy)
        }
    }

    companion object {
        private const val TURN_MILLIS = 220f
        private const val PAPER_MILLIS = 360f
        private const val REST_MILLIS = 250L
        private const val HURRY_MILLIS = 200L
        private const val MOST_SPARE = 1

        /** Who holds a key down longer than the engine can follow doesn't want it to go on afterwards. */
        private const val MOST_TURNS = 3

        /** A copy: the engine draws the next page into the same memory, and an image made of a Pixmap would show that. */
        internal fun imageOf(target: BufferTarget): Image {
            val pixels = MemorySegment.ofBuffer(target.pixels.duplicate().rewind())
            return Data.makeUninitialized(pixels.byteSize().toInt()).use { data ->
                MemorySegment.ofAddress(data.writableData()).reinterpret(pixels.byteSize()).copyFrom(pixels)
                val info = ImageInfo(target.width, target.height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
                Image.makeRaster(info, data, target.width * BufferTarget.BYTES)
            }
        }
    }
}
