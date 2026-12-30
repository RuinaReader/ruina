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

/** Speaks text, one sentence at a time. */
interface SpeechEngine : AutoCloseable {
    /** Gets the engine ready. Null if it can speak, otherwise what is missing. */
    suspend fun prepare(): SpeechProblem?

    /**
     * Without [language] the main voices, sorted by language; there can be thousands of variants. With it all voices
     * of that language. Empty if there is no usable voice; [prepare] tells why.
     */
    suspend fun voices(language: String? = null): List<SpeechVoice>

    /**
     * Counts from the next sentence on.
     *
     * @param voice the id of a voice, or null for the one the engine has for the language.
     * @param language as the book says it, or null if unknown.
     * @param rate 1 is normal.
     * @param volume from 0 to 1.
     */
    fun configure(voice: String?, language: String?, rate: Float, volume: Float)

    /** Returns when the text has been spoken. Cancelling stops the sound, and returns when it is silent. */
    suspend fun speak(text: String): SpeechResult

    override fun close()
}

data class SpeechVoice(val id: String, val name: String, val language: String)

sealed interface SpeechResult {
    data object Spoken : SpeechResult

    /** The text was most likely heard, but its end was never reported. Reading goes on with the next one. */
    data object Stalled : SpeechResult

    /** Nothing can be spoken now. */
    data class Failed(val problem: SpeechProblem) : SpeechResult
}

enum class SpeechProblem {
    NOT_INSTALLED,

    /** It is installed, but its file may not be run. */
    NOT_ALLOWED,

    /** The user or the system has forbidden to start the speech service. */
    SWITCHED_OFF,
    NO_VOICE,

    /** The service is there, but can't be started or reached, or ends again and again. */
    NOT_WORKING,
}
