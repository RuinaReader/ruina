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

import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import org.junit.Assert.assertEquals
import org.junit.Test

class ThreadTaskQueueTest {
    private val queue = ThreadTaskQueue("test queue")

    private fun isForgotten(start: (Any) -> Unit): Boolean {
        val needed = WeakReference(Any().also(start))
        repeat(50) {
            System.gc()
            if (needed.get() == null) return true
            Thread.sleep(20)
        }
        return false
    }

    @Test
    fun whatIsDoneOrCancelledIsForgotten() {
        assertEquals("done", true, isForgotten { thing ->
            val isDone = CountDownLatch(1)
            queue.post { thing.hashCode(); isDone.countDown() }
            isDone.await()
        })
        assertEquals("cancelled", true, isForgotten { thing -> queue.postDelayed(600_000) { thing.hashCode() }.cancel() })
    }
}
