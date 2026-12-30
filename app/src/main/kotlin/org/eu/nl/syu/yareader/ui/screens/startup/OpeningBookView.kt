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

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import android.view.Choreographer
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Canvas
import org.eu.nl.syu.yareader.core.SRLog
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * Covers the screen while the app starts and plays an [OpeningScene].
 *
 * The scene is drawn on a surface of its own and from a thread of its own. The main thread is at
 * its busiest just now (it builds the first screen), and an animation there would stand still.
 */
@SuppressLint("ViewConstructor")
internal class OpeningBookView(
    context: Context,
    private val signals: OpeningSignals,
    private val createScene: (ClosedBook) -> OpeningScene,
    @param:DrawableRes private val launchPicture: Int?,
    private val onFinished: () -> Unit
) : FrameLayout(context), SurfaceHolder.Callback, Choreographer.FrameCallback {
    private val log = SRLog.create("opening")
    private val surface = SurfaceView(context)
    private val renderThread = HandlerThread("opening-book", android.os.Process.THREAD_PRIORITY_DISPLAY).apply { start() }
    private val renderer = Handler(renderThread.looper)
    private val lock = ReentrantLock()

    // Guarded by lock
    private var drawable = false
    private var over = false
    private var waiting = false

    // Only used by the render thread
    private var scene: OpeningScene? = null
    private var startedAt = 0L
    private var firstFrameDrawn = false
    private var frames = 0
    private var slowFrames = 0
    private var lastFrameAt = 0L

    init {
        // For the moments before the surface has something to show
        launchPicture?.let(::setBackgroundResource)
        surface.setZOrderOnTop(true)
        surface.holder.setFormat(PixelFormat.TRANSLUCENT)
        surface.holder.addCallback(this)
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    // What was done to the picture of the page, as long as the page itself isn't there
    private val touches = ArrayList<MotionEvent>()
    private var isPageTouched = false
    private var passesTouchOn = false

    /**
     * The screen behind the book is ready to be seen.
     *
     * @param isSamePage it is the page that the picture shows, so what was done to that can be done there.
     */
    fun reveal(isSamePage: Boolean = false) {
        passesTouchOn = isSamePage
        if (signals.ready) return
        if (background == null) {
            signals.ready = true
            return
        }
        background = null
        // The window has to lose the closed book before the surface becomes transparent
        postOnAnimation { signals.ready = true }
    }

    /** Take the book away at once. */
    fun remove() {
        stopDrawing()
        (parent as? ViewGroup)?.removeView(this)
    }

    private fun stopDrawing() {
        lock.withLock { over = true }
        renderThread.quit()
    }

    /** However it goes: with the activity, for instance. */
    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopDrawing()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        lock.withLock { drawable = true }
        renderer.post {
            if (lock.withLock { over }) return@post
            if (scene == null) {
                prepareScene(closedBook(context, width, height))
            } else if (!lock.withLock { waiting.also { waiting = false } }) {
                return@post
            }
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    private fun prepareScene(book: ClosedBook) {
        val next = createScene(book)
        scene = next
        thread(name = "opening-prepare") {
            try {
                next.prepare()
            } catch (e: Throwable) {
                // The app goes on without the animation
                log.error("can't prepare the opening scene: $e")
                post { finish() }
            }
        }
    }

    override fun surfaceDestroyed(holder: SurfaceHolder) {
        lock.withLock {
            drawable = false
            // The hardware canvas keeps its own renderer for this surface. It has to go before the
            // surface does, or the graphics thread may still reach for it and take the app down.
            holder.surface.release()
        }
    }

    override fun doFrame(frameTimeNanos: Long) {
        val scene = scene ?: return
        var running = true
        lock.withLock {
            if (over) return
            if (!drawable) {
                // Not on screen: go on when there is a surface again
                waiting = true
                return
            }
            running = drawFrame(scene)
        }
        if (running) Choreographer.getInstance().postFrameCallback(this) else post { finish() }
    }

    private fun drawFrame(scene: OpeningScene): Boolean {
        val canvas = try {
            surface.holder.surface.lockHardwareCanvas()
        } catch (e: Exception) {
            log.error("no canvas for the opening book", e)
            return false
        }
        val at = SystemClock.uptimeMillis()
        if (!firstFrameDrawn) startedAt = at
        firstFrameDrawn = true
        val running = try {
            canvas.drawColor(0, PorterDuff.Mode.CLEAR)
            scene.draw(Canvas(canvas), (at - startedAt).toFloat())
        } catch (e: Exception) {
            log.error("can't draw the opening book", e)
            false
        } finally {
            surface.holder.surface.unlockCanvasAndPost(canvas)
        }
        frames++
        if (lastFrameAt != 0L && at - lastFrameAt > SLOW_FRAME) slowFrames++
        lastFrameAt = at
        if (!running) {
            val result = "opening book: $frames frames in ${at - startedAt} ms, $slowFrames slow"
            if (slowFrames > frames / 10) log.warn(result) else log.info(result)
        }
        return running
    }

    private fun finish() {
        if (parent == null) return
        val window = rootView
        val touch = if (passesTouchOn && !isPageTouched) touches.toList() else emptyList()
        remove()
        onFinished()
        if (touch.isNotEmpty()) window.post { passOn(touch, window) }
    }

    /** Repeats a tap or a swipe on the page, all at once, so that nothing else can come between. */
    private fun passOn(touch: List<MotionEvent>, window: View) {
        val later = SystemClock.uptimeMillis() - touch.last().eventTime
        for (event in touch) {
            val copy = MotionEvent.obtain(event.downTime + later, event.eventTime + later, event.action, event.x, event.y, event.metaState)
            copy.source = event.source
            window.dispatchTouchEvent(copy)
            copy.recycle()
        }
    }

    /** Only the last one counts: who taps again and again wants to go on, and not five pages further. */
    private fun remember(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touches.clear()
                isPageTouched = signals.showsPage
            }
            // Two fingers, or a long press, are about something on the page that is not there yet
            MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> {
                touches.clear()
                isPageTouched = false
            }
        }
        if (!isPageTouched) return
        touches += MotionEvent.obtain(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) {
            isPageTouched = false
            if (event.eventTime - event.downTime >= ViewConfiguration.getLongPressTimeout()) touches.clear() else signals.hasWaitingTouch = true
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        // The screen behind is in view already: it gets the touches
        if (signals.leaving && event.actionMasked == MotionEvent.ACTION_DOWN) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) signals.skip = true
        remember(event)
        return true
    }

    private companion object {
        const val SLOW_FRAME = 25L
    }
}
