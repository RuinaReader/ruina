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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import java.lang.foreign.MemorySegment
import kotlin.math.roundToInt
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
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
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Pixmap

/**
 * Shows the pages of a book in the window, each pixel as the engine has drawn it.
 *
 * @param isAnimated whether pages slide when they are turned
 */
class BookPage(private val isAnimated: () -> Boolean) : PageSurface {
    /** Has to be there before the page is shown. */
    lateinit var session: ReaderSession

    /** A picture of its own: the engine draws the next page while this one is still shown. */
    private class Picture(val image: Image) {
        fun close() {
            if (!image.isClosed) image.close()
        }
    }

    private class Turn(val from: Picture, val to: Picture, val direction: Int)

    /** The memory of pages that aren't needed any more: that of a large window is too much to be thrown away with each page. */
    private val spare = ArrayDeque<BufferTarget>()

    val allocator = PixelAllocator { width, height ->
        val used = synchronized(spare) {
            spare.removeAll { it.width != width || it.height != height }
            spare.removeFirstOrNull()
        }
        used ?: BufferTarget.ALLOCATOR.allocate(width, height)
    }

    fun release(pixels: PixelTarget) = synchronized(spare) {
        if (spare.size < MOST_SPARE) spare += pixels as BufferTarget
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
        TaskQueues.main.post { if (isCleared) picture.close() else replace(picture) }
    }

    /** On the thread of the engine, so that nobody draws into the pixels in the meantime. */
    private fun pictureOf(page: PageImage): Picture? {
        val target = page.pixels as BufferTarget
        val info = ImageInfo(target.width, target.height, ColorType.RGBA_8888, ColorAlphaType.OPAQUE)
        val address = MemorySegment.ofBuffer(target.pixels.duplicate().rewind()).address()
        return Pixmap.make(info, address, target.width * BufferTarget.BYTES).use { pixels -> Picture(Image.makeFromPixmap(pixels)) }
    }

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
        val prepared = if (isInHurry || !isAnimated()) null else prepare(direction)
        if (prepared == null) {
            session.run(command, 1)
            return false
        }
        turnedBy = 0
        turn = prepared
        replace(prepared.to)
        try {
            val motion = PageMotion(width)
            motion.start(isForward = true, speed = width / TURN_MILLIS)
            var last = withFrameNanos { it }
            while (!motion.isDone && isTurning && turns.isEmpty) {
                val now = withFrameNanos { it }
                motion.advance((now - last) / 1_000_000)
                last = now
                turnedBy = motion.position
            }
            // If something else has moved the page in the meantime, that counts
            if (isTurning) session.run(command, 1)
        } finally {
            turn = null
            prepared.from.close()
            // After the command, or at once if the page is left
            BackgroundThread.postBackground(::stopTurning)
        }
        return !turns.isEmpty
    }

    /** @return null if there is nothing that could slide, so the page has to be drawn at once */
    private suspend fun prepare(direction: Int): Turn? = BackgroundThread.await {
        val images = session.images
        if (!session.isOpen || images.width != width || images.height != height) return@await null
        val from = images.prepare(0)?.takeIf { images.isPageMode } ?: return@await null
        val to = images.prepare(direction)?.takeIf { it !== from && it.isCompatible(from) && it.position != from.position } ?: return@await null
        val fromPicture = pictureOf(from) ?: return@await null
        val toPicture = pictureOf(to) ?: return@await null
        synchronized(lock) { isTurning = true }
        Turn(fromPicture, toPicture, direction)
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
                shown?.let { draw(it, 0) }
            } else {
                val side = if (turning.direction > 0) 1 else -1
                draw(turning.from, -side * turnedBy)
                draw(turning.to, side * (this.size.width.toInt() - turnedBy))
            }
        }
    }

    private var isMeasured = false
    private var isCleared = false

    /** Never scaled. While the window gets another size, the page stays in the middle. */
    private fun DrawScope.draw(picture: Picture, left: Int) {
        val image = picture.image
        if (image.isClosed) return
        val x = ((size.width - image.width) / 2).roundToInt() + left
        val y = ((size.height - image.height) / 2).roundToInt()
        drawIntoCanvas { it.nativeCanvas.drawImage(image, x.toFloat(), y.toFloat()) }
    }

    private companion object {
        const val TURN_MILLIS = 220f
        const val REST_MILLIS = 250L
        const val HURRY_MILLIS = 200L
        const val MOST_SPARE = 2

        /** Who holds a key down longer than the engine can follow doesn't want it to go on afterwards. */
        const val MOST_TURNS = 3
    }
}
