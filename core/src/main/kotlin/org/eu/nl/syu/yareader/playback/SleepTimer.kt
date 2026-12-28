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

package org.eu.nl.syu.yareader.playback

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

sealed interface SleepGoal {
    /** @property atMillis in the time of the timer's clock. */
    data class At(val atMillis: Long) : SleepGoal
    data object EndOfChapter : SleepGoal
}

/**
 * Says how loud it should be and when to pause. The player asks [step] about twice a second while it plays,
 * and [takeChapterEnd] before it goes on to the next chapter.
 *
 * @param clock milliseconds that never jump, unlike the time of day.
 */
class SleepTimer(private val clock: () -> Long) {
    data class Step(val volume: Float, val isDue: Boolean)

    private val _goal = MutableStateFlow<SleepGoal?>(null)
    val goal: StateFlow<SleepGoal?> = _goal.asStateFlow()

    fun sleepIn(millis: Long) {
        _goal.value = SleepGoal.At(clock() + millis)
    }

    fun sleepAtChapterEnd() {
        _goal.value = SleepGoal.EndOfChapter
    }

    fun cancel() {
        _goal.value = null
    }

    /** When it is due the timer is over, and the volume is back to normal for the next time. */
    fun step(): Step {
        val goal = _goal.value as? SleepGoal.At ?: return AWAKE
        val left = goal.atMillis - clock()
        if (left <= 0) {
            _goal.value = null
            return Step(1f, isDue = true)
        }
        // Quietly, so that nobody wakes up from it
        return Step((left / FADE_MILLIS.toFloat()).coerceIn(.05f, 1f), isDue = false)
    }

    /** True once if playback should stop here. The chapter itself is told in full. */
    fun takeChapterEnd(): Boolean {
        if (_goal.value != SleepGoal.EndOfChapter) return false
        _goal.value = null
        return true
    }

    private companion object {
        const val FADE_MILLIS = 12_000L
        val AWAKE = Step(1f, isDue = false)
    }
}
