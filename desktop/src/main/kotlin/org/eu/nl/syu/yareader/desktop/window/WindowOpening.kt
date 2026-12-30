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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.AppIcon
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.desktop.DesktopProgram
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.ui.resources.Res
import org.eu.nl.syu.yareader.ui.screens.startup.ClosedBook
import org.eu.nl.syu.yareader.ui.screens.startup.FirstStartScene
import org.eu.nl.syu.yareader.ui.screens.startup.LastBookScene
import org.eu.nl.syu.yareader.ui.screens.startup.OpeningBook
import org.eu.nl.syu.yareader.ui.screens.startup.OpeningPictures
import org.eu.nl.syu.yareader.ui.screens.startup.OpeningScene
import org.eu.nl.syu.yareader.ui.screens.startup.OpeningSignals
import org.eu.nl.syu.yareader.ui.screens.startup.StoryScene
import org.jetbrains.skia.Image

/** The scenes that cover the window at the start of the program, and while a book is opened. On Android they are played by `StartupOpening`. */
class WindowOpening(private val program: DesktopProgram) {

    /** @property pace says how far everything is, if nobody else does */
    class Playing internal constructor(
        internal val ground: Color,
        internal val pace: suspend OpeningSignals.() -> Unit,
        internal val createScene: suspend (ClosedBook, OpeningSignals) -> OpeningScene
    ) {
        val signals = OpeningSignals()

        internal var isDark by mutableStateOf(false)

        // Found out while it is drawn
        internal var isOver = false
    }

    private var current by mutableStateOf<Playing?>(null)

    val isPlaying: Boolean get() = current != null

    /** A book is taken from the shelf, which hasn't gone dark yet. An empty page in its place would be a flash of light. */
    val isShelfInSight: Boolean get() = current?.isDark == false

    /** For a start that leads to the library. */
    fun playStory() {
        if (isWanted(isStory = true)) current = Playing(DESK, STORY_PACE) { book, signals -> StoryScene(loadPictures(), book, signals) }
    }

    /** Also once more, because somebody wants to see it: then whatever is set about animations. */
    fun playFirstStart(isReplay: Boolean = false) {
        if (isReplay && isPlaying || !isReplay && !isWanted(isStory = true)) return
        current = Playing(DESK, { ready = true }) { book, signals ->
            FirstStartScene(loadPictures(), book, signals, Res.readBytes("files/${AppIcon.DEFAULT.bannerFile}").decodeToString())
        }
    }

    /** Somebody has to say when the book is ready. @return null if this isn't to be shown */
    fun playBook(book: OpeningBook): Playing? {
        if (!isWanted(isStory = false)) return null
        return Playing(if (book.isLaunch) DESK else Color.Transparent, {}) { closed, signals -> LastBookScene(loadPictures(), closed, signals, book) }.also { current = it }
    }

    /** Without its end: there is nothing to open to. */
    fun remove(playing: Playing?) {
        if (current === playing) current = null
    }

    /** Whoever does something wants to go on. */
    fun hurry() {
        current?.signals?.skip = true
    }

    private fun isWanted(isStory: Boolean): Boolean = program.services.areAnimationsOn &&
        when (SettingsManager.OpeningAnimation.fromCode(program.settings.getString(PropNames.App.OPENING_ANIMATION))) {
            SettingsManager.OpeningAnimation.ALL -> true
            SettingsManager.OpeningAnimation.BOOKS -> !isStory
            SettingsManager.OpeningAnimation.OFF -> false
        }

    @Composable
    fun Content() {
        val playing = current ?: return
        key(playing) { Stage(playing) }
    }

    @Composable
    private fun Stage(playing: Playing) {
        val density = LocalDensity.current
        var size by remember { mutableStateOf(IntSize.Zero) }
        var scene by remember { mutableStateOf<OpeningScene?>(null) }
        var time by remember { mutableFloatStateOf(0f) }
        LaunchedEffect(size) {
            if (size == IntSize.Zero) return@LaunchedEffect
            // Many desktops give a new window its size only after it is there
            if (scene != null && time > SETTLED) return@LaunchedEffect remove(playing)
            try {
                val next = playing.createScene(closedBook(size, density), playing.signals)
                scene = next
                withContext(Dispatchers.Default) { next.prepare() }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // The program goes on without the animation
                log.error("can't prepare the opening scene", e)
                remove(playing)
            }
        }
        LaunchedEffect(scene != null) {
            if (scene == null) return@LaunchedEffect
            launch { playing.pace(playing.signals) }
            var last = withFrameNanos { it }
            while (!playing.isOver) withFrameNanos { now ->
                // Where the program had something else to do the scene goes on, and doesn't jump
                time += ((now - last) / 1e6f).coerceAtMost(LONGEST_FRAME)
                last = now
                if (time > NIGHTFALL) playing.isDark = true
            }
            remove(playing)
        }
        Canvas(
            // What is cut out of it shows the pages behind it
            Modifier.fillMaxSize().graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).onSizeChanged { size = it }.pointerInput(playing) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) playing.signals.skip = true
                        event.changes.forEach { it.consume() }
                    }
                }
            }
        ) {
            val shown = scene
            if (shown == null) drawRect(playing.ground) else if (!playing.isOver) drawIntoCanvas { playing.isOver = !shown.draw(it, time) }
        }
    }

    private fun closedBook(size: IntSize, density: Density): ClosedBook = with(density) {
        // The sizes that Android has for phones and tablets
        val (width, height) = when {
            size.width.toDp() >= 720.dp && size.height.toDp() >= 600.dp -> 329.dp to 470.dp
            size.height.toDp() >= 420.dp -> 217.dp to 310.dp
            else -> 175.dp to 250.dp
        }
        ClosedBook(density.density, width.toPx(), height.toPx(), size.width, size.height, density.fontScale)
    }

    private companion object {
        val log = SRLog.create("opening")
        val DESK = Color(0xFF0A1127)

        /** In milliseconds. */
        const val LONGEST_FRAME = 40f
        const val SETTLED = 600f
        const val NIGHTFALL = 200f

        // Everything is there already when the window opens. But a story has to be told
        val STORY_PACE: suspend OpeningSignals.() -> Unit = {
            delay(450)
            while (step < OpeningSignals.STEPS) {
                step++
                delay(230)
            }
            ready = true
        }

        // Loaded per scene so the 3+ MB of decoded opening bitmaps are not pinned after startup
        fun loadPictures() = OpeningPictures(read("cover"), read("shadow")) { read("endpaper") }

        fun read(name: String): ImageBitmap {
            val file = WindowOpening::class.java.getResourceAsStream("/startup/startup_$name.webp") ?: throw IOException("no picture $name")
            return Image.makeFromEncoded(file.use { it.readBytes() }).use { it.toComposeImageBitmap() }
        }
    }
}
