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

package org.eu.nl.syu.yareader.desktop.sound

import kotlin.math.roundToInt

/**
 * speech-dispatcher counts speed from -100 to 100 without saying what that means. These points were measured with
 * eSpeak NG; other voices may differ a little.
 */
internal object SpeechSpeed {
    private val points = listOf(.49f to -100, .73f to -50, 1f to 0, 1.42f to 25, 2.01f to 60, 2.61f to 100)

    /** Slower and faster than this nothing changes, so the slider ends there. */
    val range: ClosedFloatingPointRange<Float> = points.first().first..points.last().first

    fun toService(rate: Float): Int {
        val wanted = effective(rate)
        val (from, to) = points.zipWithNext().first { (_, next) -> wanted <= next.first }
        val part = (wanted - from.first) / (to.first - from.first)
        return (from.second + part * (to.second - from.second)).roundToInt()
    }

    /** The speed that is really heard. */
    fun effective(rate: Float): Float = if (rate.isNaN()) 1f else rate.coerceIn(range)
}

/** Where the slider for speed ends on the desktop. */
val SPEECH_RATE_RANGE: ClosedFloatingPointRange<Float> get() = SpeechSpeed.range
