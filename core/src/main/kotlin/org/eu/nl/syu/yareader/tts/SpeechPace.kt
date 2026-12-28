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

/**
 * Knows from the sentences so far how long the next one may take, to notice when the end of one is never reported.
 *
 * Every voice has a pace of its own. Not thread-safe.
 */
class SpeechPace {
    private val measured = HashMap<String, ArrayDeque<Double>>()

    /** Remembers how long [voice] took. Only for sentences whose end was reported. */
    fun record(voice: String, text: String, rate: Float, millis: Long) {
        val size = weigh(text)
        // What is left of a very short text is mostly the pause after it
        if (size < 15) return
        val paces = measured.getOrPut(voice) { ArrayDeque() }
        paces.addLast((millis - PAUSE_MILLIS).coerceAtLeast(1) * rate.toDouble() / size)
        if (paces.size > REMEMBERED) paces.removeFirst()
    }

    fun expectedMillis(voice: String, text: String, rate: Float): Long =
        (PAUSE_MILLIS + weigh(text) * (paceOf(voice) ?: UNKNOWN_PACE) / rate).toLong()

    /**
     * After this time the end of the sentence won't come any more.
     *
     * @param isUnreliable the service is known to lose ends. Then waiting costs more than cutting off a last sound.
     */
    fun limitMillis(voice: String, text: String, rate: Float, isUnreliable: Boolean = false): Long {
        val expected = expectedMillis(voice, text, rate)
        return when {
            paceOf(voice) == null -> expected * 3 + 5_000
            isUnreliable -> expected * 13 / 10 + 700
            else -> expected * 2 + 2_000
        }
    }

    /** Milliseconds for a letter at normal speed. The middle, because some ends are only reported seconds late. */
    private fun paceOf(voice: String): Double? = measured[voice]?.takeIf { it.size >= ENOUGH }?.sorted()?.let { it[it.size / 2] }

    private companion object {
        const val PAUSE_MILLIS = 300L
        const val UNKNOWN_PACE = 70.0
        const val ENOUGH = 3
        const val REMEMBERED = 20

        /** The length of a text in letters as they are spoken: "1984" takes much longer than four letters. */
        fun weigh(text: String): Int {
            var size = 0
            var i = 0
            while (i < text.length) {
                val code = text.codePointAt(i)
                size += when {
                    Character.isWhitespace(code) -> 1
                    Character.isDigit(code) -> 6
                    // Characters of East Asian scripts are syllables or words
                    Character.isLetter(code) -> if (code in 0x2E80..0xDFFF || code >= 0x20000) 4 else 1
                    // Emoji are described in words
                    code >= 0x1F000 || Character.getType(code) == Character.OTHER_SYMBOL.toInt() -> 25
                    code == '%'.code || code == '&'.code || Character.getType(code) == Character.MATH_SYMBOL.toInt() ||
                        Character.getType(code) == Character.CURRENCY_SYMBOL.toInt() -> 8
                    else -> 1
                }
                i += Character.charCount(code)
            }
            return size
        }
    }
}
