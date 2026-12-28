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

package org.eu.nl.syu.yareader.audio

import kotlinx.coroutines.flow.StateFlow

/**
 * Plays one audio file at a time. Which one comes next, and saving the place, is up to whoever uses it.
 *
 * Nothing in here throws or waits: what went wrong is in [state], also when the system has no player at all.
 */
interface AudioOutput : AutoCloseable {
    val state: StateFlow<AudioState>

    /** Replaces what was open. [state] belongs to the new file as soon as this returns. */
    fun open(source: AudioSource, positionMillis: Long, speed: Float, playNow: Boolean)

    /** Goes on. After the end it begins again, after a failure it tries the same place again. */
    fun play()
    fun pause()
    fun seekTo(millis: Long)
    fun setSpeed(speed: Float)

    /** From 0 to 1, for falling asleep quietly. The volume of the computer is not touched. */
    fun setVolume(volume: Float)

    /** Takes the file out of the player. */
    fun stop()

    /** Ends the player for good. */
    override fun close()
}

/** @property location a path on the desktop, a document address on Android. */
data class AudioSource(val location: String)

enum class AudioStatus { EMPTY, LOADING, PLAYING, PAUSED, ENDED, FAILED }

data class AudioState(
    val status: AudioStatus = AudioStatus.EMPTY,
    val source: AudioSource? = null,
    val positionMillis: Long = 0L,
    /** What the file says. It can be wrong in both directions. */
    val durationMillis: Long? = null,
    val speed: Float = 1f,
    /** It is playing or about to: what the button shows. */
    val isPlayWanted: Boolean = false,
    /** Only with [AudioStatus.ENDED]: false if the file stopped long before its end, so it must be damaged. */
    val isComplete: Boolean = false,
    /** Only with [AudioStatus.FAILED]. */
    val problem: AudioProblem? = null,
)

enum class AudioProblem {
    /** The system has no usable player: on Linux, libmpv is missing. */
    NO_PLAYER,

    /** There is nothing to play the sound on, or it has gone away. */
    NO_DEVICE,
    FILE_MISSING,
    NO_ACCESS,

    /** Not a sound file, or damaged beyond use. */
    NOT_AUDIO,
    OTHER,
}
