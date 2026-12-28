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

import org.eu.nl.syu.yareader.audio.AudioFileTags
import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.audio.AudioSource
import org.eu.nl.syu.yareader.audio.AudioTags
import org.eu.nl.syu.yareader.audio.AudioTagsResult
import java.nio.file.Files
import kotlin.math.roundToLong

/**
 * Reads tags by opening files paused and without a sound device, a few milliseconds each. The player for it is kept, because
 * a scan asks for hundreds of files. One file at a time.
 */
class MpvTags internal constructor(private val load: () -> LibMpv?) : AudioTags {
    constructor() : this({ LibMpv.load() })

    private var reader: MpvPlayer? = null

    @Synchronized
    override fun read(source: AudioSource): AudioTagsResult {
        source.problem()?.let { return AudioTagsResult.Failed(it) }
        val player = reader ?: load()?.open(SILENT)?.also { reader = it } ?: return AudioTagsResult.Failed(AudioProblem.NO_PLAYER)
        val problem = player.openFile(source) { it is MpvEvent.Loaded }
        if (problem != null) {
            // Its state is unknown after a file that didn't answer
            if (problem == AudioProblem.OTHER) close()
            return AudioTagsResult.Failed(problem)
        }
        val tags = AudioFileTags(
            title = player.tag("title"),
            artist = player.tag("artist"),
            album = player.tag("album"),
            albumArtist = player.tag("album_artist"),
            genre = player.tag("genre"),
            trackNumber = player.tag("track")?.substringBefore('/')?.trim()?.toIntOrNull()?.takeIf { it > 0 },
            durationMillis = player.double("duration")?.takeIf { it > 0 }?.let { (it * 1000).roundToLong() },
            hasCover = player.hasCover()
        )
        player.command("stop")
        if (player.await { it is MpvEvent.Ended } == null) close()
        return AudioTagsResult.Found(tags)
    }

    /** libmpv doesn't hand out the picture itself, so a second player draws it into nothing and saves that. */
    @Synchronized
    override fun cover(source: AudioSource): ByteArray? {
        if ((read(source) as? AudioTagsResult.Found)?.tags?.hasCover != true) return null
        val player = load()?.open(SILENT + DRAW_COVER) ?: return null
        val folder = Files.createTempDirectory("ruina-cover")
        val file = folder.resolve("cover.png")
        return try {
            if (player.openFile(source) { it is MpvEvent.Ready } != null) return null
            player.command("screenshot-to-file", file.toString(), "video")
            if (Files.exists(file)) Files.readAllBytes(file).takeIf { it.isNotEmpty() } else null
        } finally {
            player.destroy()
            Files.deleteIfExists(file)
            Files.deleteIfExists(folder)
        }
    }

    @Synchronized
    override fun close() {
        reader?.destroy()
        reader = null
    }

    private fun MpvPlayer.openFile(source: AudioSource, isDone: (MpvEvent) -> Boolean): AudioProblem? {
        if (command("loadfile", source.location) < 0) return AudioProblem.OTHER
        val event = await { isDone(it) || it is MpvEvent.Ended } ?: return AudioProblem.OTHER
        return if (event is MpvEvent.Ended) audioProblemOf(event) else null
    }

    private fun MpvPlayer.await(isDone: (MpvEvent) -> Boolean): MpvEvent? {
        val end = System.nanoTime() + 10_000_000_000L
        while (true) {
            val left = (end - System.nanoTime()) / 1e9
            if (left <= 0) return null
            val event = waitEvent(left)
            if (event is MpvEvent.Shutdown) return null
            if (isDone(event)) return event
        }
    }

    private fun MpvPlayer.tag(name: String): String? = string("metadata/by-key/$name")?.trim()?.ifEmpty { null }

    private fun MpvPlayer.hasCover(): Boolean =
        (0 until (long("track-list/count") ?: 0)).any { flag("track-list/$it/albumart") }

    private companion object {
        val SILENT = listOf("ao" to "null", "pause" to "yes")
        val DRAW_COVER = listOf("vo" to "null", "vid" to "auto", "audio-display" to "embedded-first", "aid" to "no")
    }
}
