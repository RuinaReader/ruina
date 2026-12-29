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

import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioPlaceTest {
    private val chapters = listOf(60_000L, 5_000L, 60_000L).mapIndexed { i, it -> AudioChapter(title = "$i", fileName = "$i", uri = "$i", sortOrder = i, durationMs = it) }

    private fun book(chapter: Int, position: Long, updatedAt: Long) =
        AudiobookInfo(id = 1, folderPath = "a", folderName = "a", title = "a", chapters = chapters, progress = AudiobookProgress(1, chapter, position, updatedAt))

    @Test
    fun aBookGoesOnWhereItWasLeft() {
        val now = 100 * 60_000L
        assertEquals(AudioPlace(2, 30_000), book(2, 30_000, now - 60_000).placeToGoOn(now = now))
        assertEquals("after a while some seconds are repeated", AudioPlace(2, 20_000), book(2, 30_000, 0).placeToGoOn(now = now))
        assertEquals(AudioPlace(2, 0), book(2, 3_000, 0).placeToGoOn(now = now))
        assertEquals(AudioPlace(0, 0), book(2, 30_000, 0).placeToGoOn(0, now))
        assertEquals("chapters are gone", AudioPlace(2, 0), book(7, 30_000, 0).placeToGoOn(now = now))
    }

    @Test
    fun skippingCrossesTheBordersOfChapters() {
        assertEquals(AudioPlace(0, 40_000), AudioPlace(0, 10_000).movedBy(30_000, chapters, null))
        assertEquals(AudioPlace(2, 15_000), AudioPlace(0, 50_000).movedBy(30_000, chapters, null))
        assertEquals("the player knows it better", AudioPlace(0, 80_000), AudioPlace(0, 50_000).movedBy(30_000, chapters, 90_000))
        assertEquals(AudioPlace(0, 57_000), AudioPlace(2, 2_000).movedBy(-10_000, chapters, null))
        assertEquals(AudioPlace(0, 0), AudioPlace(0, 4_000).movedBy(-10_000, chapters, null))
    }
}
