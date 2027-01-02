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

package org.eu.nl.syu.yareader.desktop.platform

import java.util.concurrent.LinkedBlockingDeque
import java.util.concurrent.ScheduledThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import org.eu.nl.syu.yareader.core.Cancellable
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueue

/** A queue with a thread of its own, for as long as the program runs. A task that fails doesn't stop the next one. */
class ThreadTaskQueue(name: String) : TaskQueue {
    private val tasks = LinkedBlockingDeque<() -> Unit>()

    init {
        // The engine calls itself once for each level of a book's structure, which can take more than Java's 1 MB
        Thread(null, ::run, name, STACK_SIZE).apply { isDaemon = true }.start()
    }

    private fun run() {
        ofThread.set(this)
        while (true) runNext()
    }

    /** In a function of its own, which forgets the task. In the loop, it would be kept until there is another one. */
    private fun runNext() {
        val task = tasks.take()
        try {
            task()
        } catch (e: Throwable) {
            log.error("a task of '${Thread.currentThread().name}' has failed", e)
        }
    }

    override fun post(task: () -> Unit) = tasks.putLast(task)

    override fun postFirst(task: () -> Unit) = tasks.putFirst(task)

    override fun postDelayed(delayMillis: Long, task: () -> Unit): Cancellable = delayed(delayMillis, task, ::post)

    override val isCurrent: Boolean get() = ofThread.get() === this

    companion object {
        private val log = SRLog.create("queue")
        private const val STACK_SIZE = 16L * 1024 * 1024
        private val ofThread = ThreadLocal<TaskQueue>()
        private val clock = ScheduledThreadPoolExecutor(1) { Thread(it, "delays").apply { isDaemon = true } }.apply {
            // Otherwise it keeps what was cancelled until its time has come
            removeOnCancelPolicy = true
        }

        /** The queue whose thread is running this. */
        fun current(): TaskQueue? = ofThread.get()

        /** Also for queues whose thread belongs to somebody else, such as that of the window. */
        internal fun delayed(delayMillis: Long, task: () -> Unit, post: (() -> Unit) -> Unit): Cancellable {
            val isCancelled = AtomicBoolean()
            // It may be waiting in the queue already when it is cancelled
            val timer = clock.schedule({ post { if (!isCancelled.get()) task() } }, delayMillis, TimeUnit.MILLISECONDS)
            return Cancellable {
                isCancelled.set(true)
                timer.cancel(false)
            }
        }
    }
}
