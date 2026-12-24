/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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
import android.view.ViewGroup
import android.widget.FrameLayout
import org.eu.nl.syu.yareader.R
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
    private val isLaunch: Boolean,
    private val onFirstFrame: () -> Unit,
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

    // Only used by the render thread
    private var scene: OpeningScene? = null
    private var startedAt = 0L
    private var firstFrameSent = false
    private var frames = 0
    private var slowFrames = 0
    private var lastFrameAt = 0L

    init {
        // The closed book, for the moments before the surface has something to show
        if (isLaunch) setBackgroundResource(R.drawable.startup_window)
        surface.setZOrderOnTop(true)
        surface.holder.setFormat(PixelFormat.TRANSLUCENT)
        surface.holder.addCallback(this)
        addView(surface, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    /** The screen behind the book is ready to be seen. */
    fun reveal() {
        if (signals.ready) return
        background = null
        // The window has to lose the closed book before the surface becomes transparent.
        postOnAnimation { postOnAnimation { signals.ready = true } }
    }

    /** Take the book away at once. */
    fun remove() {
        lock.withLock { over = true }
        (parent as? ViewGroup)?.removeView(this)
        renderThread.quitSafely()
    }

    override fun surfaceCreated(holder: SurfaceHolder) = Unit

    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {
        lock.withLock { drawable = true }
        renderer.post {
            if (scene == null) {
                val next = createScene(ClosedBook(context, width, height))
                scene = next
                thread(name = "opening-prepare") {
                    try {
                        next.prepare()
                    } catch (e: Throwable) {
                        // The scene stays at the closed book; the app goes on without the animation.
                        log.error("can't prepare the opening scene: $e")
                        post { finish() }
                    }
                }
                Choreographer.getInstance().postFrameCallback(this)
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
            if (drawable) running = drawFrame(scene)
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
        if (!firstFrameSent) startedAt = at
        val running = try {
            canvas.drawColor(0, PorterDuff.Mode.CLEAR)
            scene.draw(canvas, (at - startedAt).toFloat())
        } finally {
            surface.holder.surface.unlockCanvasAndPost(canvas)
        }
        frames++
        if (lastFrameAt != 0L && at - lastFrameAt > SLOW_FRAME) slowFrames++
        lastFrameAt = at
        if (!firstFrameSent) {
            firstFrameSent = true
            post(onFirstFrame)
        }
        if (!running) log.info("opening book: $frames frames in ${at - startedAt} ms, $slowFrames slow")
        return running
    }

    private fun finish() {
        if (parent == null) return
        remove()
        onFinished()
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (event.actionMasked == MotionEvent.ACTION_DOWN) signals.skip = true
        return true
    }

    private companion object {
        const val SLOW_FRAME = 25L
    }
}
