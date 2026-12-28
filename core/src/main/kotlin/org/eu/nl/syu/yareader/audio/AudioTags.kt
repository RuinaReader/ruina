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

/** Reads what an audio file says about itself, without playing it. Blocks, so not for the main thread. */
interface AudioTags : AutoCloseable {
    fun read(source: AudioSource): AudioTagsResult

    /** The picture inside the file as PNG or JPEG, or null if it has none. */
    fun cover(source: AudioSource): ByteArray?

    override fun close()
}

sealed interface AudioTagsResult {
    data class Found(val tags: AudioFileTags) : AudioTagsResult
    data class Failed(val problem: AudioProblem) : AudioTagsResult
}

data class AudioFileTags(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val albumArtist: String? = null,
    val genre: String? = null,
    val trackNumber: Int? = null,
    val durationMillis: Long? = null,
    val hasCover: Boolean = false,
)
