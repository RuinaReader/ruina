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

import android.app.Service

abstract class AbstractService(name: String) : Service() {
    private val mQueue = ThreadTaskQueue(name)

    val name: String
        get() = mQueue.name

    override fun onDestroy() {
        mQueue.close(5000)
    }

    /**
     * Post a task (runnable) to run in a background service thread.
     * Exceptions will be ignored, just dumped into log.
     * @param task is task to execute
     */
    protected fun postTask(task: AbstractTask) {
        log.verbose("Posting task $task")
        mQueue.post(task::run)
    }

    /**
     * Post a delayed task (runnable) to run in a background service thread.
     * Exceptions will be ignored, just dumped into log.
     * @param task is task to execute
     * @param delay delay in milliseconds
     */
    protected fun postTask(task: AbstractTask, delay: Long) {
        log.verbose("Posting task $task with delay $delay")
        mQueue.postDelayed(delay, task::run)
    }

    /**
     * Post runnable to run in a background service thread.
     * @param runnable is runnable to execute
     */
    protected fun postRunnable(runnable: Runnable) {
        log.verbose("Posting runnable")
        mQueue.post(runnable::run)
    }

    /**
     * Post delayed runnable to run in a background service thread.
     * Exceptions will be ignored, just dumped into log.
     * @param runnable is task to execute
     * @param delay delay in milliseconds
     */
    protected fun postRunnable(runnable: Runnable, delay: Long) {
        log.verbose("Posting runnable with delay $delay")
        mQueue.postDelayed(delay, runnable::run)
    }

    /**
     * Send task to queue, if specified, otherwise run immediately.
     * Exceptions will be ignored, just dumped into log.
     * @param queue is queue to send task to, null to run immediately
     * @param task is Runnable to execute
     */
    protected fun sendTask(queue: TaskQueue?, task: Runnable) {
        try {
            if (queue != null) {
                log.verbose("Sending task to $queue")
                queue.post(task::run)
            } else {
                log.verbose("No queue provided: executing task in current thread")
                task.run()
            }
        } catch (e: Exception) {
            log.error("Exception in task", e)
        }
    }

    companion object {
        private val log = SRLog.create("bssvc")
    }
}