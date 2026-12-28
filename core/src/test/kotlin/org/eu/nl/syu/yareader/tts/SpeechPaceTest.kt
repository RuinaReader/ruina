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

package org.eu.nl.syu.yareader.tts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechPaceTest {
    private val pace = SpeechPace()
    private val sentence = "This is a sentence of quite an ordinary length, as books have them."

    private fun learn(millis: Long, rate: Float = 1f, voice: String = "a") = repeat(5) { pace.record(voice, sentence, rate, millis) }

    @Test
    fun learnsHowFastAVoiceIs() {
        learn(8_000)
        assertEquals(8_000.0, pace.expectedMillis("a", sentence, 1f).toDouble(), 100.0)
        assertEquals(4_150.0, pace.expectedMillis("a", sentence, 2f).toDouble(), 100.0)
        // Another voice isn't known by that
        assertTrue(pace.expectedMillis("b", sentence, 1f) < 6_000)
    }

    @Test
    fun theSpeedDoesNotMatterForLearning() {
        learn(4_150, rate = 2f)
        assertEquals(8_000.0, pace.expectedMillis("a", sentence, 1f).toDouble(), 100.0)
    }

    @Test
    fun aLateEndDoesNotSpoilTheLimit() {
        learn(4_000)
        val before = pace.limitMillis("a", sentence, 1f)
        pace.record("a", sentence, 1f, 14_000)
        assertEquals(before, pace.limitMillis("a", sentence, 1f))
    }

    @Test
    fun theLimitIsGenerousUnlessTheServiceIsKnownToStall() {
        learn(4_000)
        val expected = pace.expectedMillis("a", sentence, 1f)
        assertTrue(pace.limitMillis("a", sentence, 1f) >= expected * 2)
        assertTrue(pace.limitMillis("a", sentence, 1f, isUnreliable = true) in expected + 700..expected + 2_500)
    }

    @Test
    fun numbersAndForeignScriptsTakeLonger() {
        val letters = pace.expectedMillis("a", "abcdefgh", 1f)
        assertTrue(pace.expectedMillis("a", "12345678", 1f) > letters * 3)
        assertTrue(pace.expectedMillis("a", "山路を登りながら", 1f) > letters * 2)
        assertTrue(pace.expectedMillis("a", "😀😀😀", 1f) > 3_000)
        assertTrue(pace.limitMillis("a", "", 1f) > 0)
    }
}
