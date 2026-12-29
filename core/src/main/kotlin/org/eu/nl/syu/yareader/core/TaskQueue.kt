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

fun interface Cancellable {
    fun cancel()
}

/** Runs tasks one after the other, in the order in which they were posted. */
interface TaskQueue {

    fun post(task: () -> Unit)

    /** Before all tasks that are already waiting. */
    fun postFirst(task: () -> Unit)

    /** Not before [delayMillis] have passed; other tasks can run until then. */
    fun postDelayed(delayMillis: Long, task: () -> Unit): Cancellable

    /** Whether the calling code runs on this queue. */
    val isCurrent: Boolean
}

/** The queues of the app. The platform sets them at its start, before anything is posted. */
object TaskQueues {

    /** The only one that may touch the screen. No other queue waits for it while it may wait for that queue. */
    lateinit var main: TaskQueue

    /** The only one that calls the reader engine. */
    lateinit var engine: TaskQueue

    /** Finds the queue that the calling code runs on. */
    @Volatile
    var finder: () -> TaskQueue? = { null }

    /** Null on a thread without a queue, such as one of a coroutine. */
    fun current(): TaskQueue? = finder()

    /** Where answers go: to the queue that asked, or else to the main one. */
    fun currentOrMain(): TaskQueue = current() ?: main
}
