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
import org.eu.nl.syu.yareader.audio.AudioTagsResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.rules.Timeout
import java.io.ByteArrayInputStream
import javax.imageio.ImageIO

class MpvTagsTest {
    @get:Rule
    val limit: Timeout = Timeout.seconds(30)

    @get:Rule
    val folder = TemporaryFolder()

    private fun source(name: String, content: ByteArray) = AudioSource(folder.newFile(name).apply { writeBytes(content) }.path)

    @Test
    fun readsTagsAndCover() {
        assumeMpv()
        assumeProgram("ffmpeg")
        val sound = source("sound.wav", wav(3)).location
        val picture = source("cover.png", picture(90, 60)).location
        MpvTags().use { reader ->
            for (name in listOf("book.m4a", "chapter.mp3")) {
                val file = "${folder.root}/$name"
                run(
                    "ffmpeg", "-loglevel", "error", "-i", sound, "-i", picture, "-map", "0", "-map", "1", "-c:v", "copy",
                    "-disposition:v", "attached_pic", "-metadata", "title=Глава 2 = ; #", "-metadata", "artist=Reader",
                    "-metadata", "album=The Book", "-metadata", "album_artist=Writer", "-metadata", "genre=Audiobook",
                    "-metadata", "track=2/12", file
                )
                val tags = (reader.read(AudioSource(file)) as AudioTagsResult.Found).tags
                // Some versions of ffmpeg count the silence that an MP3 begins and ends with
                assertEquals(3_000.0, tags.durationMillis!!.toDouble(), 200.0)
                assertEquals(
                    AudioFileTags("Глава 2 = ; #", "Reader", "The Book", "Writer", "Audiobook", 2, tags.durationMillis, hasCover = true), tags
                )
                val cover = ImageIO.read(ByteArrayInputStream(reader.cover(AudioSource(file))))
                assertEquals(90 to 60, cover.width to cover.height)
                assertTrue("red on the left", cover.getRGB(10, 30) shr 16 and 0xFF > 150)
            }
        }
    }

    @Test
    fun aFileWithoutTagsHasOnlyItsLength() {
        assumeMpv()
        val file = source("track 01.wav", wav(4))
        source("cover.png", picture(10, 10))
        MpvTags().use {
            assertEquals(AudioTagsResult.Found(AudioFileTags(durationMillis = 4_000)), it.read(file))
            assertNull("the picture beside it isn't in it", it.cover(file))
        }
    }

    @Test
    fun badFilesDoNotSpoilTheNext() {
        assumeMpv()
        val good = source("good.wav", wav(1))
        val bad = source("bad.mp3", "nothing to hear".toByteArray())
        MpvTags().use {
            repeat(20) { _ ->
                assertEquals(AudioTagsResult.Failed(AudioProblem.NOT_AUDIO), it.read(bad))
                assertEquals(AudioTagsResult.Found(AudioFileTags(durationMillis = 1_000)), it.read(good))
            }
            assertEquals(AudioTagsResult.Failed(AudioProblem.FILE_MISSING), it.read(AudioSource("missing.mp3")))
        }
    }

    @Test
    fun withoutLibmpvItSaysSo() {
        MpvTags { null }.use {
            assertEquals(AudioTagsResult.Failed(AudioProblem.NO_PLAYER), it.read(source("a.wav", wav(1))))
        }
    }
}
