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

import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.audio.AudioMediaIdCodec
import org.eu.nl.syu.yareader.audio.AudioOutput
import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.audio.AudioSource
import org.eu.nl.syu.yareader.audio.AudioState
import org.eu.nl.syu.yareader.audio.AudioStatus
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.core.TaskQueues
import org.eu.nl.syu.yareader.core.asDispatcher
import org.eu.nl.syu.yareader.playback.AudioPlace
import org.eu.nl.syu.yareader.playback.AudiobookPlayer
import org.eu.nl.syu.yareader.playback.AudiobookPlayer.Now
import org.eu.nl.syu.yareader.playback.MediaCommand
import org.eu.nl.syu.yareader.playback.NowPlaying
import org.eu.nl.syu.yareader.playback.SleepGoal
import org.eu.nl.syu.yareader.playback.SleepTimer
import org.eu.nl.syu.yareader.playback.movedBy
import org.eu.nl.syu.yareader.playback.placeToGoOn
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf

/** Plays the chapters of a book one after another, and remembers the place. For the thread of the window. */
class DesktopAudioPlayer private constructor(
    private val library: AudioLibrary,
    private val files: DesktopAudiobookFiles,
    private val turns: () -> SoundTurns,
    outputFactory: () -> AudioOutput,
    private val tell: (String) -> Unit
) : AudiobookPlayer, SoundTurns.Player {
    constructor(
        library: AudioLibrary,
        files: DesktopAudiobookFiles,
        turns: () -> SoundTurns,
        tell: (String) -> Unit
    ) : this(library, files, turns, ::MpvOutput, tell)

    constructor(
        library: AudioLibrary,
        files: DesktopAudiobookFiles,
        turns: () -> SoundTurns,
        output: AudioOutput,
        tell: (String) -> Unit
    ) : this(library, files, turns, { output }, tell)

    private val main = TaskQueues.main.asDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val startedOutput = lazy(outputFactory)
    private val output: AudioOutput by startedOutput
    private var isWatchingOutput = false
    private val timer = SleepTimer { System.nanoTime() / 1_000_000 }
    private var ticker: Job? = null
    private var isEndReached = false
    private var cover: String? = null

    private val _now = MutableStateFlow<Now?>(null)
    override val now = _now.asStateFlow()
    private val _position = MutableStateFlow(0L)
    override val position = _position.asStateFlow()
    private val _speed = MutableStateFlow(library.speed)
    override val speed = _speed.asStateFlow()
    override val sleep get() = timer.goal

    private fun watchOutput() {
        if (isWatchingOutput) return
        isWatchingOutput = true
        // What it was told may be older than what was opened meanwhile
        scope.launch { output.state.collect { refresh() } }
    }

    override fun open(book: AudiobookInfo, chapter: Int?, play: Boolean) {
        val chapters = book.orderedChapters()
        if (chapters.isEmpty()) return
        val current = _now.value
        if (current != null && current.book.id == book.id && current.chapters.map { it.uri } == chapters.map { it.uri }) {
            if (chapter != null) goToChapter(chapter.coerceIn(chapters.indices), play) else if (play) resume()
            return
        }
        if (current != null) saveProgress()
        val place = book.placeToGoOn(chapter)
        _now.value = Now(book, chapters, place.chapter)
        findCover(book)
        load(place, play)
    }

    private fun load(place: AudioPlace, play: Boolean) {
        watchOutput()
        isEndReached = false
        _position.value = place.positionMs
        _now.update { it?.copy(index = place.chapter) }
        val file = _now.value?.chapter?.let { files.fileOf(it.uri) }
        // Without a folder there is no such file either
        output.open(AudioSource(file?.path.orEmpty()), place.positionMs, _speed.value, play)
        refresh()
    }

    private fun findCover(book: AudiobookInfo) {
        cover = null
        val address = book.coverUri ?: return
        scope.launch {
            val file = withContext(Dispatchers.IO) { files.coverFile(address) }
            if (_now.value?.book?.id != book.id) return@launch
            cover = file?.path
            show()
        }
    }

    private fun refresh() {
        val before = _now.value ?: return
        val state = output.state.value
        if (state.status == AudioStatus.EMPTY) return
        if (state.status == AudioStatus.ENDED && !isEndReached) return onChapterEnd(state)
        // Many times in a second, and each one means to draw the screen again
        if (state.status != AudioStatus.PLAYING || abs(state.positionMillis - _position.value) >= STEP) _position.value = state.positionMillis
        val length = state.durationMillis ?: 0L
        val now = before.copy(
            // Nobody has told yet how long it is
            chapters = if (length == 0L || before.chapter?.durationMs != 0L) before.chapters
            else before.chapters.mapIndexed { i, it -> if (i == before.index) it.copy(durationMs = length) else it },
            isPlaying = state.isPlayWanted, isWaiting = state.isPlayWanted && state.status == AudioStatus.LOADING, problem = state.problem
        )
        _now.value = now
        if (state.status == AudioStatus.PLAYING) startTicker() else ticker?.cancel()
        if (before.isPlaying && !now.isPlaying) saveProgress()
        show()
    }

    private fun onChapterEnd(state: AudioState) {
        val now = _now.value ?: return
        if (!state.isComplete) tell(textOf(Res.string.audio_ended_early, now.chapter?.title.orEmpty()))
        val falls = timer.takeChapterEnd()
        if (now.index < now.chapters.lastIndex) {
            load(AudioPlace(now.index + 1, 0L), play = !falls)
            saveProgress()
        } else {
            isEndReached = true
            refresh()
        }
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            var ticks = 0
            while (true) {
                delay(TICK)
                val step = timer.step()
                if (step.isDue) pause()
                output.setVolume(step.volume)
                if (++ticks % (SAVE_EACH / TICK) == 0L) saveProgress()
            }
        }
    }

    /** For the player of the desktop. */
    private fun show() {
        val now = _now.value ?: return
        val state = output.state.value
        turns().show(
            this,
            NowPlaying(
                id = "audiobook ${AudioMediaIdCodec.encode(now.book.id ?: 0L, now.index)}", title = now.chapter?.title.orEmpty(),
                artist = now.book.artist, album = now.book.title, cover = cover, isPlaying = now.isPlaying, positionMillis = state.positionMillis,
                durationMillis = state.durationMillis ?: now.chapter?.durationMs?.takeIf { it > 0 }, speed = state.speed,
                canGoNext = now.index < now.chapters.lastIndex, canSeek = true
            )
        )
    }

    private fun resume() {
        if (isEndReached) load(AudioPlace(0, 0L), play = true) else output.play()
        refresh()
    }

    override fun pause() {
        output.pause()
        refresh()
    }

    override fun toggle() = if (_now.value?.isPlaying == true) pause() else resume()

    override fun seekTo(positionMs: Long) {
        isEndReached = false
        output.seekTo(positionMs)
        refresh()
        saveProgress()
    }

    override fun skip(deltaMs: Long) {
        val now = _now.value ?: return
        val state = output.state.value
        val place = AudioPlace(now.index, state.positionMillis).movedBy(deltaMs, now.chapters, state.durationMillis)
        if (place.chapter == now.index) return seekTo(place.positionMs)
        load(place, now.isPlaying)
        saveProgress()
    }

    override fun goToChapter(index: Int, play: Boolean) {
        val now = _now.value ?: return
        if (index !in now.chapters.indices) return
        load(AudioPlace(index, 0L), play || now.isPlaying)
        saveProgress()
    }

    override fun setSpeed(speed: Float) {
        _speed.value = speed
        library.speed = speed
        if (startedOutput.isInitialized()) output.setSpeed(speed)
    }

    override fun sleepIn(millis: Long) = wakeUp { sleepIn(millis) }

    override fun sleepAtChapterEnd() = wakeUp { sleepAtChapterEnd() }

    override fun cancelSleep() = wakeUp { cancel() }

    private fun wakeUp(change: SleepTimer.() -> Unit) {
        timer.change()
        if (startedOutput.isInitialized()) output.setVolume(1f)
    }

    override fun timeLeft(goal: SleepGoal.At): Long = goal.atMillis - System.nanoTime() / 1_000_000

    override fun stop() {
        saveProgress()
        clear()
        if (startedOutput.isInitialized()) output.stop()
    }

    private fun clear() {
        cancelSleep()
        ticker?.cancel()
        if (_now.value == null) return
        _now.value = null
        turns().leave(this)
    }

    private fun progress(): AudiobookProgress? {
        val now = _now.value ?: return null
        return AudiobookProgress(now.book.id ?: return null, now.index, output.state.value.positionMillis)
    }

    private fun saveProgress() {
        progress()?.let(library::saveProgress)
    }

    override fun onCommand(command: MediaCommand) {
        when (command) {
            MediaCommand.Play -> if (_now.value?.isPlaying == false) resume()
            MediaCommand.Pause, MediaCommand.Stop -> pause()
            MediaCommand.Toggle -> toggle()
            MediaCommand.Next -> nextChapter()
            MediaCommand.Previous -> previousChapter()
            is MediaCommand.SeekBy -> skip(command.millis)
            is MediaCommand.SeekTo -> seekTo(command.millis)
            is MediaCommand.SetSpeed -> setSpeed(command.speed.coerceIn(.5f, 3f))
            MediaCommand.ShowApp -> Unit
        }
    }

    /** At the end of the program. Returns when the place is saved. */
    suspend fun close() {
        val last = withContext(main) { progress().also { clear() } }
        scope.cancel()
        last?.let { library.keepProgress(it) }
        if (startedOutput.isInitialized()) output.close()
    }

    private companion object {
        const val STEP = 250L
        const val TICK = 500L
        const val SAVE_EACH = 5000L
    }
}
