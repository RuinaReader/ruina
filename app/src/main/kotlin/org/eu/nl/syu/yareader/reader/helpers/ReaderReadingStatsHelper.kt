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