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

package org.eu.nl.syu.yareader.reader

import org.eu.nl.syu.yareader.core.Utils

/**
 * Counts how long the open book has been read. Can be asked from any thread.
 *
 * @param isCounted false while time doesn't count at all, as in incognito mode
 * @param mayBegin false for a book whose time is complete, because it was finished
 * @param onRead gets each stretch of time that was read, in milliseconds
 */
class ReadingClock(
    private val isCounted: () -> Boolean = { true },
    private val mayBegin: () -> Boolean = { true },
    private val now: () -> Long = Utils::uptime,
    private val onRead: (millis: Long) -> Unit,
) {
    private var begin: Long? = null
    private var sum = 0L

    /** Something lies on the page: nothing counts, even if the window comes back to the front. */
    private var isPaused = false

    /** Milliseconds, with those from before the book was opened. */
    val total: Long
        @Synchronized get() = sum

    /** For another book, or if the user has changed the number. The clock goes on if it runs. */
    @Synchronized
    fun setTotal(millis: Long) {
        sum = millis
    }

    /** For a book that is just being opened. */
    @Synchronized
    fun reset(millis: Long) {
        begin = null
        sum = millis
    }

    @Synchronized
    fun start() {
        if (begin == null && !isPaused && isCounted() && mayBegin()) begin = now()
    }

    fun stop() = count(goesOn = false)

    /** Adds the time until now to [total]. */
    fun update() = count(goesOn = true)

    @Synchronized
    fun pause() {
        isPaused = true
        stop()
    }

    @Synchronized
    fun resume() {
        isPaused = false
        start()
    }

    @Synchronized
    private fun count(goesOn: Boolean) {
        val since = begin ?: return
        if (!isCounted()) {
            if (!goesOn) begin = null
            return
        }
        val end = now()
        begin = if (goesOn) end else null
        sum += end - since
        onRead(end - since)
    }
}
