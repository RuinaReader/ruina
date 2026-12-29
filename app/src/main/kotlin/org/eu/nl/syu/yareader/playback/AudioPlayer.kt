/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2024-2026 Ruina Contributors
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

import android.content.ComponentName
import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudioLibrary
import org.eu.nl.syu.yareader.audio.AudioMediaIdCodec
import org.eu.nl.syu.yareader.audio.AudioProblem
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.playback.AudiobookPlayer.Now
import kotlin.coroutines.resume

/** The sound itself comes from [AudioPlaybackService]. */
class AudioPlayer(private val app: Context, private val library: AudioLibrary) : AudiobookPlayer {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var opening: Job? = null
    private var ticker: Job? = null

    private val _now = MutableStateFlow<Now?>(null)
    override val now: StateFlow<Now?> = _now.asStateFlow()

    private val _position = MutableStateFlow(0L)

    override val position: StateFlow<Long> = _position.asStateFlow()

    private val _speed = MutableStateFlow(library.speed)
    override val speed: StateFlow<Float> = _speed.asStateFlow()

    private val _sleep = MutableStateFlow<SleepGoal?>(null)
    override val sleep: StateFlow<SleepGoal?> = _sleep.asStateFlow()

    override fun open(book: AudiobookInfo, chapter: Int?, play: Boolean) {
        val chapters = book.orderedChapters()
        if (chapters.isEmpty()) return
        opening?.cancel()
        val current = _now.value
        val isShown = current != null && current.book.id == book.id && current.chapters.map { it.uri } == chapters.map { it.uri }
        val (index, start) = book.placeToGoOn(chapter)
        if (!isShown) {
            saveProgress()
            // Right away: the screens needn't wait for the player to get ready
            _now.value = Now(book, chapters, index, isPlaying = play, isWaiting = play)
            _position.value = start
        }
        opening = scope.launch {
            val player = connect()
            if (player == null) {
                _now.update { it?.copy(isPlaying = false, isWaiting = false, problem = AudioProblem.OTHER) }
                return@launch
            }
            if (isShown && player.mediaItemCount == chapters.size) {
                if (chapter != null) player.seekTo(chapter.coerceIn(chapters.indices), 0L)
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
            } else {
                _speed.value = library.speed
                player.setMediaItems(chapters.mapIndexed { i, it -> mediaItem(book, it, i) }, index, start)
                player.setPlaybackSpeed(_speed.value)
                player.prepare()
            }
            if (play) player.play()
            refresh()
        }
    }

    private fun mediaItem(book: AudiobookInfo, chapter: AudioChapter, index: Int) = MediaItem.Builder()
        .setMediaId(AudioMediaIdCodec.encode(book.id ?: 0L, index))
        .setUri(chapter.uri)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(chapter.title)
                .setArtist(listOfNotNull(book.title, book.artist).joinToString(" · "))
                .setAlbumTitle(book.title)
                .setTrackNumber(index + 1)
                .setArtworkUri(book.coverUri?.toUri())
                .build()
        )
        .build()

    override fun toggle() {
        val player = controller ?: return
        when {
            player.playWhenReady && player.playbackState != Player.STATE_ENDED && !isFailed() -> player.pause()
            else -> {
                if (player.playbackState == Player.STATE_ENDED) player.seekTo(0, 0L)
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
                player.play()
            }
        }
        refresh()
    }

    private fun isFailed() = _now.value?.problem != null

    override fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        refresh()
    }

    override fun skip(deltaMs: Long) {
        val player = controller ?: return
        val chapters = _now.value?.chapters ?: return
        val (index, target) = AudioPlace(player.currentMediaItemIndex, player.currentPosition).movedBy(deltaMs, chapters, player.duration)
        player.seekTo(index, target)
        refresh()
    }

    override fun goToChapter(index: Int, play: Boolean) {
        val player = controller ?: return
        if (index !in 0 until player.mediaItemCount) return
        player.seekTo(index, 0L)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        if (play) player.play()
        refresh()
    }

    override fun setSpeed(speed: Float) {
        _speed.value = speed
        controller?.setPlaybackSpeed(speed)
        library.speed = speed
    }

    override fun sleepIn(millis: Long) = setSleep(SleepGoal.At(SystemClock.elapsedRealtime() + millis))

    override fun sleepAtChapterEnd() = setSleep(SleepGoal.EndOfChapter)

    override fun cancelSleep() = setSleep(null)

    private fun setSleep(goal: SleepGoal?) {
        _sleep.value = goal
        controller?.volume = 1f
    }

    override fun timeLeft(goal: SleepGoal.At): Long = goal.atMillis - SystemClock.elapsedRealtime()

    override fun stop() {
        opening?.cancel()
        saveProgress()
        setSleep(null)
        _now.value = null
        controller?.run {
            stop()
            clearMediaItems()
        }
    }

    private fun saveProgress() {
        val now = _now.value ?: return
        val id = now.book.id ?: return
        library.saveProgress(AudiobookProgress(id, now.index, controller?.currentPosition ?: _position.value))
    }

    private suspend fun connect(): MediaController? {
        controller?.takeIf { it.isConnected }?.let { return it }
        controller?.release()
        controller = null
        val service = SessionToken(app, ComponentName(app, AudioPlaybackService::class.java))
        val connecting = MediaController.Builder(app, service).buildAsync()
        return suspendCancellableCoroutine { waiting ->
            connecting.addListener({
                val built = try {
                    connecting.get()
                } catch (e: Exception) {
                    log.error("can't connect to the player", e)
                    null
                }
                controller = built
                built?.addListener(listener)
                if (waiting.isActive) waiting.resume(built)
            }, ContextCompat.getMainExecutor(app))
        }
    }

    private fun refresh() {
        val player = controller ?: return
        if (player.mediaItemCount == 0) return
        _position.value = player.currentPosition.coerceAtLeast(0L)
        val index = player.currentMediaItemIndex
        _now.update { now ->
            now?.copy(
                index = index.coerceIn(now.chapters.indices),
                isPlaying = player.playWhenReady && player.playbackState != Player.STATE_ENDED && player.playerError == null,
                isWaiting = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING,
                problem = if (player.playerError == null) null else AudioProblem.OTHER
            )
        }
        if (player.isPlaying) startTicker() else ticker?.cancel()
    }

    private fun startTicker() {
        if (ticker?.isActive == true) return
        ticker = scope.launch {
            while (true) {
                val player = controller ?: break
                _position.value = player.currentPosition.coerceAtLeast(0L)
                fallAsleep(player)
                delay(500)
            }
        }
    }

    private fun fallAsleep(player: Player) {
        val left = when (val sleep = _sleep.value) {
            null -> return
            is SleepGoal.At -> timeLeft(sleep)
            SleepGoal.EndOfChapter -> if (player.duration > 0) ((player.duration - player.currentPosition) / _speed.value).toLong() else return
        }
        // Quietly, so that nobody wakes up from it. The end of a chapter is still told in full.
        if (_sleep.value is SleepGoal.At && left < FADE) player.volume = (left / FADE.toFloat()).coerceIn(.05f, 1f)
        if (left > (if (_sleep.value is SleepGoal.At) 0L else 300L)) return
        player.pause()
        setSleep(null)
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()

        override fun onPlayerError(error: PlaybackException) {
            log.error("can't play '${_now.value?.chapter?.fileName}'", error)
        }
    }

    private companion object {
        val log = SRLog.create("audioplayer")
        const val FADE = 12_000L
    }
}
