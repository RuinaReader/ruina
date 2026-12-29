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

import java.util.concurrent.ConcurrentLinkedDeque
import javax.swing.SwingUtilities
import org.eu.nl.syu.yareader.core.Cancellable
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.core.TaskQueue
import org.eu.nl.syu.yareader.desktop.platform.ThreadTaskQueue

/** Runs tasks on the thread of the window, in between everything else that it does. */
class WindowTaskQueue : TaskQueue {
    private val tasks = ConcurrentLinkedDeque<() -> Unit>()

    override fun post(task: () -> Unit) {
        tasks.addLast(task)
        SwingUtilities.invokeLater(::runNext)
    }

    override fun postFirst(task: () -> Unit) {
        tasks.addFirst(task)
        SwingUtilities.invokeLater(::runNext)
    }

    private fun runNext() {
        val task = tasks.pollFirst() ?: return
        try {
            task()
        } catch (e: Exception) {
            log.error("a task of the window has failed", e)
        }
    }

    override fun postDelayed(delayMillis: Long, task: () -> Unit): Cancellable = ThreadTaskQueue.delayed(delayMillis, task, ::post)

    override val isCurrent: Boolean get() = SwingUtilities.isEventDispatchThread()

    private companion object {
        val log = SRLog.create("window")
    }
}
