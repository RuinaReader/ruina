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

package org.eu.nl.syu.yareader.core

import kotlin.coroutines.suspendCoroutine
import org.eu.nl.syu.yareader.engine.EngineTask
import org.eu.nl.syu.yareader.engine.EngineTaskHandler

/** The engine's queue and the main one, with the names that most of the app uses for them. */
object BackgroundThread {
    private val log = SRLog.create("bgth")

    /** Whether the calling thread is this one. */
    val isCurrent: Boolean
        get() = TaskQueues.engine.isCurrent

    /**
     * Throws exception if not in background thread.
     */
    fun ensureBackground() = ensure(TaskQueues.engine, "background")

    /**
     * Throws exception if not in GUI thread.
     */
    fun ensureGUI() = ensure(TaskQueues.main, "GUI")

    private fun ensure(queue: TaskQueue, name: String) {
        if (queue.isCurrent) return
        val error = IllegalStateException("not in $name thread")
        log.error("not in $name thread", error)
        throw error
    }

    /**
     * Post runnable to be executed in background thread.
     *
     * @param task  is runnable to execute in background thread.
     * @param delay is delay before running task, in millis
     */
    fun postBackground(task: Runnable, delay: Long) = post(TaskQueues.engine, task, delay)

    fun postBackground(task: Runnable) = postBackground(task, 0)

    /**
     * Post runnable to be executed in GUI thread
     *
     * @param task  is runnable to execute in GUI thread
     * @param delay is delay before running task, in millis
     */
    fun postGUI(task: Runnable, delay: Long) = post(TaskQueues.main, task, delay)

    fun postGUI(task: Runnable) = postGUI(task, 0)

    private fun post(queue: TaskQueue, task: Runnable, delay: Long) {
        if (delay > 0) queue.postDelayed(delay) { runLogged(task) } else queue.post(task::run)
    }

    /** An exception in a task that comes later isn't worth ending the app for. */
    private fun runLogged(task: Runnable) {
        try {
            task.run()
        } catch (e: Throwable) {
            log.error("Exception while processing task: $task", e)
        }
    }

    /**
     * Run task instantly if called from the same thread, or post it through message queue otherwise.
     *
     * @param task is task to execute
     */
    fun executeBackground(task: Runnable) {
        if (isCurrent) task.run() else postBackground(task)
    }

    /**
     * Run task instantly if called from the same thread, or post it through message queue otherwise.
     *
     * @param task is task to execute
     */
    fun executeGUI(task: Runnable) {
        if (TaskQueues.main.isCurrent) runLogged(task) else TaskQueues.main.post { runLogged(task) }
    }

    /**
     * Run a block in this thread and wait for the result without blocking the caller.
     */
    suspend fun <T> await(block: () -> T): T = suspendCoroutine { continuation ->
        postBackground { continuation.resumeWith(runCatching(block)) }
    }

    fun executeEngineTask(task: EngineTask) = executeBackground(EngineTaskHandler(task))

    fun postEngineTask(task: EngineTask) = postBackground(EngineTaskHandler(task))
}
