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

import kotlinx.coroutines.flow.StateFlow
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.settings.KeyValueStore
import org.eu.nl.syu.yareader.settings.PropNames.App

/**
 * The one player for audiobooks. All screens show and control the same one, and it goes on when they are
 * left. To be used on the main thread.
 */
interface AudiobookPlayer {
    /** What is in the player. */
    data class Now(
        val book: AudiobookInfo,
        val chapters: List<AudioChapter>,
        val index: Int = 0,
        /** It is playing or about to: what the button shows. */
        val isPlaying: Boolean = false,
        /** It should be playing, but nothing is heard yet. */
        val isWaiting: Boolean = false,
        /** Why nothing can be heard. */
        val problem: AudioProblem? = null
    ) {
        val chapter: AudioChapter? get() = chapters.getOrNull(index)
    }

    val now: StateFlow<Now?>

    /** The place in the chapter in milliseconds. */
    val position: StateFlow<Long>

    val speed: StateFlow<Float>

    val sleep: StateFlow<SleepGoal?>

    /**
     * Puts a book into the player, at the place where it was left. If it is there already, it just goes on.
     *
     * @param chapter begin with this one instead.
     */
    fun open(book: AudiobookInfo, chapter: Int? = null, play: Boolean = true)

    fun toggle()

    fun seekTo(positionMs: Long)

    /** Moves by [deltaMs], also across the borders of chapters. */
    fun skip(deltaMs: Long)

    fun goToChapter(index: Int, play: Boolean = true)

    /** Back to the beginning of the chapter, or to the one before if it has only just begun. */
    fun previousChapter() {
        val index = now.value?.index ?: return
        goToChapter(if (position.value > 4000L || index == 0) index else index - 1, play = false)
    }

    fun nextChapter() {
        val index = now.value?.index ?: return
        goToChapter(index + 1, play = false)
    }

    fun setSpeed(speed: Float)

    fun sleepIn(millis: Long)

    fun sleepAtChapterEnd()

    fun cancelSleep()

    /** @return milliseconds until then. */
    fun timeLeft(goal: SleepGoal.At): Long

    /** Takes the book out of the player. */
    fun stop()
}

/** How far the two buttons beside "Play" go, in seconds. */
data class AudioSkips(val back: Int, val forward: Int) {
    companion object {
        const val BACK = 10
        const val FORWARD = 30
        val CHOICES = listOf(5, 10, 15, 20, 30, 45, 60)

        fun of(settings: KeyValueStore): AudioSkips {
            fun seconds(key: String, usual: Int) = settings.getString(key)?.toIntOrNull()?.takeIf { it in 1..600 } ?: usual
            return AudioSkips(seconds(App.AUDIO_SKIP_BACK, BACK), seconds(App.AUDIO_SKIP_FORWARD, FORWARD))
        }
    }
}

data class AudioPlace(val chapter: Int, val positionMs: Long)

/** Where to go on with a book, or the start of [chapter]. */
fun AudiobookInfo.placeToGoOn(chapter: Int? = null, now: Long = System.currentTimeMillis()): AudioPlace {
    val chapters = orderedChapters()
    val place = progress?.takeIf { chapter == null }
    val index = (chapter ?: place?.chapterIndex ?: 0).coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
    if (place == null || place.chapterIndex != index) return AudioPlace(index, 0L)
    // After a while one doesn't know what the last sentence was
    val isLongAgo = now - place.updatedAt > 20 * 60_000L
    return AudioPlace(index, (place.positionMs - if (isLongAgo) 10_000L else 0L).coerceAtLeast(0L))
}

/** @param length of the current chapter if the player knows it better. */
fun AudioPlace.movedBy(deltaMs: Long, chapters: List<AudioChapter>, length: Long?): AudioPlace {
    var index = chapter
    var target = positionMs + deltaMs
    fun length(i: Int) = (if (i == chapter) length?.takeIf { it > 0 } else null) ?: chapters[i].durationMs
    while (target < 0 && index > 0 && length(index - 1) > 0) target += length(--index)
    while (index < chapters.lastIndex && length(index) in 1..target) target -= length(index++)
    return AudioPlace(index, target.coerceAtLeast(0L))
}
