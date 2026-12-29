/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
 * Modified by Ruina Contributors.
 *
 * book reader based on crengine-ng
 * Copyright (C) 2024 by Aleksey Chernov <valexlin@gmail.com>
 *
 * Based on CoolReader project code at https://github.com/buggins/coolreader
 * Copyright (C) 2010-2021 by Vadim Lopatin <coolreader.org@gmail.com>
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

package org.eu.nl.syu.yareader.animation

import android.graphics.Canvas
import android.os.Build
import android.os.SystemClock
import android.view.SurfaceHolder
import org.eu.nl.syu.yareader.core.SRLog
import java.util.concurrent.atomic.AtomicBoolean

class AnimationThread(surfaceHolder: SurfaceHolder?) : Thread("AnimationThread") {

    private var mSurfaceHolder: SurfaceHolder? = null
    @Volatile
    private var mAnimation: AbstractAnimation? = null
    private var mOnCompleteCallback: (() -> Unit)? = null
    private var mOnStopCallback: (() -> Unit)? = null
    private var mPostFrameRenderCallback: ((Canvas) -> Unit)? = null
    private val mStopRequested = AtomicBoolean(false)
    private val mIsAnimationActive = AtomicBoolean(false)
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val mWaitObject = Object()
    @Suppress("PLATFORM_CLASS_MAPPED_TO_KOTLIN")
    private val mSyncObject = Object()
    private var mLastFrameTime = 0L

    /**
     * Lets a page go by itself.
     *
     * @param forward to the end of the turn, or back
     * @param speed in pixels per millisecond
     * @param acceleration see [org.eu.nl.syu.yareader.reader.PageMotion.start]
     * @param completeCallback is run when it has arrived
     */
    fun startAnimation(
        animation: AbstractAnimation,
        forward: Boolean,
        speed: Float,
        acceleration: Float,
        completeCallback: (() -> Unit)?
    ) {
        synchronized(mSyncObject) {
            mAnimation = animation
            animation.motion.start(forward, speed, acceleration)
            mLastFrameTime = SystemClock.uptimeMillis()
            mOnCompleteCallback = completeCallback
        }
        synchronized(mWaitObject) {
            mWaitObject.notifyAll()
        }
    }

    /**
     * Sets on stop runnable. This runnable is run every time the animation stops.
     *
     * @param callback callback function to call
     */
    fun setOnStopCallback(callback: (() -> Unit)?) {
        synchronized(mSyncObject) {
            mOnStopCallback = callback
        }
    }

    fun setPostFrameRenderCallback(callback: ((Canvas) -> Unit)?) {
        synchronized(mSyncObject) {
            mPostFrameRenderCallback = callback
        }
    }

    /**
     * Stop current animation.
     * Blocked while the last frame is being rendered.
     */
    fun stopAnimation() {
        synchronized(mSyncObject) {
            mAnimation = null
        }
        synchronized(mWaitObject) {
            mWaitObject.notifyAll()
        }
    }

    /**
     * Stop current animation and run a block while no frame is being rendered.
     */
    fun stopAnimationAndRun(block: () -> Unit) {
        synchronized(mSyncObject) {
            mAnimation = null
            block()
        }
        synchronized(mWaitObject) {
            mWaitObject.notifyAll()
        }
    }

    /**
     * Returns animation status.
     *
     * @return animation status, true if animation is active, false - otherwise.
     */
    val isAnimationActive: Boolean
        get() = mAnimation != null || mIsAnimationActive.get()

    /**
     * Stops this animation thread. After this operation, no animation can be started.
     */
    fun shutdown() {
        log.debug("stop, waiting")
        synchronized(mWaitObject) {
            mStopRequested.compareAndSet(false, true)
            mWaitObject.notifyAll()
        }
        // wait thread to die
        while (true) {
            try {
                join()
                break
            } catch (ignored: InterruptedException) {
            }
        }
    }

    override fun run() {
        var waitNeeded: Boolean
        while (!mStopRequested.get()) {
            var needCallOnComplete = false
            var needCallOnStop = false
            synchronized(mSyncObject) {
                // 1. check is animation object is set
                if (null != mAnimation) {
                    mIsAnimationActive.compareAndSet(false, true)
                    // 2. increase/advance animation
                    val now = SystemClock.uptimeMillis()
                    mAnimation!!.motion.advance(now - mLastFrameTime)
                    mLastFrameTime = now
                    // 3. render frame
                    var canvas: Canvas? = null
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        try {
                            canvas = mSurfaceHolder!!.lockHardwareCanvas()
                        } catch (ignored: Exception) {
                        }
                    }
                    try {
                        if (canvas == null) canvas = mSurfaceHolder!!.lockCanvas()
                        if (canvas != null) {
                            //Log.i(TAG, "render frame...");
                            if (!mAnimation!!.renderFrame(canvas)) {
                                log.error("failed to render frame, stopping animation!")
                                mAnimation!!.motion.moveTo(0)
                                if (!mAnimation!!.renderFrame(canvas))
                                    log.error("failed to render frame (in reset position)!")
                                mAnimation = null
                            }
                            mPostFrameRenderCallback?.invoke(canvas)
                        } else {
                            log.error("failed to lock canvas, stopping animation!")
                            mAnimation = null
                        }
                    } finally {
                        if (canvas != null) {
                            mSurfaceHolder!!.unlockCanvasAndPost(canvas)
                        }
                    }
                    waitNeeded = false
                    if (null != mAnimation && mAnimation!!.motion.isDone) {
                        // animation is done
                        // 4. call onComplete callback & unset animation object
                        log.debug("animation finished")
                        mAnimation = null
                        waitNeeded = true
                        needCallOnComplete = true
                    }
                    if (null == mAnimation) {
                        mIsAnimationActive.compareAndSet(true, false)
                        needCallOnStop = true
                    }
                } else {
                    waitNeeded = true
                    // if animation stopped via stopAnimation() method
                    if (mIsAnimationActive.compareAndSet(true, false)) {
                        needCallOnStop = true
                        mOnCompleteCallback = null
                    }
                }
            } // synchronized (m_syncObject)
            if (needCallOnComplete) {
                mOnCompleteCallback?.invoke()
                mOnCompleteCallback = null
                needCallOnComplete = false
            }
            if (needCallOnStop) {
                // 'onStop' callback must be called after the 'onComplete' callback
                mOnCompleteCallback = null
                mOnStopCallback?.invoke()
                needCallOnStop = false
            }
            if (mStopRequested.get()) {
                log.debug("exiting, since stop requested (1)")
                break
            }
            // 5. waiting for the animation object.
            if (waitNeeded) {
                synchronized(mWaitObject) {
                    try {
                        mWaitObject.wait(0)
                    } catch (e: InterruptedException) {
                        log.debug("wait interrupted: $e")
                    } catch (e: IllegalMonitorStateException) {
                        log.debug(e.toString())
                    }
                }
            }
            if (mStopRequested.get()) {
                log.debug("exiting, since stop requested (2)")
                break
            }
        }
        log.debug("animation thread is finished")
    }

    companion object {
        private val log = SRLog.create("animth")
    }

    init {
        priority = MIN_PRIORITY
        synchronized(mSyncObject) {
            mAnimation = null
            mSurfaceHolder = surfaceHolder
            mOnStopCallback = null
            mOnCompleteCallback = null
        }
        log.debug("AnimationThread created")
    }
}