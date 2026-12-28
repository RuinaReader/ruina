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

package org.eu.nl.syu.yareader.core

import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** A [TaskQueue] on one of Android's loopers. */
open class LooperTaskQueue(looper: () -> Looper) : TaskQueue {

    constructor(looper: Looper) : this({ looper })

    // Not before the first use: a looper of its own means a thread
    protected val handler by lazy { Handler(looper()) }

    override fun post(task: () -> Unit) {
        handler.post(task)
    }

    override fun postFirst(task: () -> Unit) {
        handler.postAtFrontOfQueue(task)
    }

    override fun postDelayed(delayMillis: Long, task: () -> Unit): Cancellable {
        val runnable = Runnable(task)
        handler.postDelayed(runnable, delayMillis)
        return Cancellable { handler.removeCallbacks(runnable) }
    }

    override val isCurrent: Boolean
        get() = Looper.myLooper() === handler.looper

    companion object {
        /** The main queue, the engine's, and the way to find the queue of a thread. */
        fun install() {
            TaskQueues.main = LooperTaskQueue(Looper.getMainLooper())
            TaskQueues.engine = ThreadTaskQueue("Engine")
            TaskQueues.finder = { Looper.myLooper()?.let { LooperTaskQueue(it) } }
        }
    }
}

/** A queue with a thread of its own, which starts with the first task. */
class ThreadTaskQueue(val name: String) : LooperTaskQueue({ HandlerThread(name).apply { start() }.looper }) {

    /**
     * Ends the thread after the tasks that are waiting now. Later ones aren't run.
     * @return false if they weren't done after [timeoutMillis]
     */
    fun close(timeoutMillis: Long): Boolean {
        val done = CountDownLatch(1)
        post { done.countDown() }
        val isDone = done.await(timeoutMillis, TimeUnit.MILLISECONDS)
        handler.looper.quitSafely()
        return isDone
    }
}
