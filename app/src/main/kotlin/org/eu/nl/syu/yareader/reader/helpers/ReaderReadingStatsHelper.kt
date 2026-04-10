/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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

package org.eu.nl.syu.yareader.reader.helpers

import org.eu.nl.syu.yareader.core.Utils

internal class ReaderReadingStatsHelper {
    fun startReading(currentStartTime: Long): Long {
        return if (currentStartTime == 0L) Utils.uptime() else currentStartTime
    }

    fun stopReading(
        currentStartTime: Long,
        currentDuration: Long,
        saveSession: (Long, Long) -> Unit
    ): Pair<Long, Long> {
        if (currentStartTime <= 0L) {
            return Pair(currentStartTime, currentDuration)
        }
        val elapsed = Utils.uptimeElapsed(currentStartTime)
        saveSession(currentStartTime, elapsed)
        return Pair(0L, currentDuration + elapsed)
    }

    fun updateReading(
        currentStartTime: Long,
        currentDuration: Long,
        saveSession: (Long, Long) -> Unit
    ): Pair<Long, Long> {
        if (currentStartTime <= 0L) {
            return Pair(currentStartTime, currentDuration)
        }
        val elapsed = Utils.uptimeElapsed(currentStartTime)
        saveSession(currentStartTime, elapsed)
        return Pair(Utils.uptime(), currentDuration + elapsed)
    }
}