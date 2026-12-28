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

package org.eu.nl.syu.yareader.engine

import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineTaskTest {

    private class TestTask : EngineTask() {
        override fun work() = setTaskRequireWait()
        override fun done() = Unit
        override fun fail(e: Exception) = throw e
        fun finish() = setTaskDone()
    }

    private fun waiter(task: EngineTask) = thread(isDaemon = true) { task.awaitTaskDone() }

    @Test
    fun aTaskThatIsAlreadyDoneIsNotWaitedFor() {
        val task = TestTask().apply { work(); finish() }
        val waiter = waiter(task)
        waiter.join(WAIT_MS)
        assertFalse(waiter.isAlive)
    }

    @Test
    fun theSignalIsNotLostWhenItComesWhileTheWaitBegins() {
        repeat(5_000) {
            val task = TestTask().apply { work() }
            val start = CyclicBarrier(2)
            val waiter = thread(isDaemon = true) { start.await(); task.awaitTaskDone() }
            start.await()
            task.finish()
            waiter.join(WAIT_MS)
            assertFalse("round $it", waiter.isAlive)
        }
    }

    @Test
    fun aWakeUpWithoutTheTaskBeingDoneIsIgnored() {
        val task = TestTask().apply { work() }
        val waiter = waiter(task)
        while (waiter.state != Thread.State.WAITING) Thread.sleep(1)
        synchronized(task.waitObject) { task.waitObject.notifyAll() }
        waiter.join(50)
        assertTrue(waiter.isAlive)
        task.finish()
        waiter.join(WAIT_MS)
        assertFalse(waiter.isAlive)
    }

    private companion object {
        const val WAIT_MS = 5_000L
    }
}
