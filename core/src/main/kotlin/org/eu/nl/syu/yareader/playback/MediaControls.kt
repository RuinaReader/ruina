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

/** The media keys and the player that the system shows. Without them playback works all the same. */
interface MediaControls : AutoCloseable {
    /** Can be called as often as the place changes. Null takes the player away. */
    fun show(item: NowPlaying?)

    /** [listener] may be called on any thread. A later one replaces it. */
    fun onCommand(listener: (MediaCommand) -> Unit)

    override fun close()
}

data class NowPlaying(
    /** Tells chapters apart: another id is another track, the same id is the same with a new state. */
    val id: String,
    val title: String,
    val artist: String? = null,
    val album: String? = null,
    /** Path of a picture file. */
    val cover: String? = null,
    val isPlaying: Boolean = false,
    val positionMillis: Long = 0L,
    /** Null where there is none, as in reading aloud. */
    val durationMillis: Long? = null,
    val speed: Float = 1f,
    val canGoNext: Boolean = true,
    val canGoPrevious: Boolean = true,
    val canSeek: Boolean = false,
)

sealed interface MediaCommand {
    data object Play : MediaCommand
    data object Pause : MediaCommand
    data object Toggle : MediaCommand
    data object Stop : MediaCommand
    data object Next : MediaCommand
    data object Previous : MediaCommand
    data class SeekBy(val millis: Long) : MediaCommand
    data class SeekTo(val millis: Long) : MediaCommand
    data class SetSpeed(val speed: Float) : MediaCommand

    /** Bring the window of the app to the front. */
    data object ShowApp : MediaCommand
}
