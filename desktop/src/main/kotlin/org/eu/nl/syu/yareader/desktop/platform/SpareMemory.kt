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

import kotlin.concurrent.thread
import kotlin.math.abs

/**
 * Gives back to the computer what the program doesn't need any more, such as after an import. Java only does that when it
 * cleans up, and it only cleans up when it runs out of space: a program that rests would keep hundreds of MB for hours.
 *
 * It waits until nothing happens, because cleaning up stops the program for a few hundredths of a second.
 */
class SpareMemory(private val cleanUp: () -> Unit = System::gc, private val measure: () -> Heap = ::currentHeap) {

    /** @property size what Java has taken from the computer, in bytes. @property used the part of it that isn't free */
    data class Heap(val size: Long, val used: Long)

    private var usedBefore = Long.MAX_VALUE

    /** As big as it was after the last time. What is left then is really needed. */
    private var needed = 0L

    fun start() {
        thread(name = "spare memory", isDaemon = true, priority = Thread.MIN_PRIORITY) {
            while (true) {
                Thread.sleep(INTERVAL)
                step()
            }
        }
    }

    internal fun step() {
        val now = measure()
        val isResting = abs(now.used - usedBefore) < RESTING
        usedBefore = now.used
        if (!isResting || now.size < needed + WORTH_IT) return
        cleanUp()
        measure().let {
            needed = it.size
            usedBefore = it.used
        }
    }

    private companion object {
        /** Milliseconds. */
        const val INTERVAL = 5_000L

        /** A page that is turned needs more in this time. */
        const val RESTING = 1L shl 20
        const val WORTH_IT = 32L shl 20

        fun currentHeap() = Runtime.getRuntime().run { Heap(totalMemory(), totalMemory() - freeMemory()) }
    }
}
