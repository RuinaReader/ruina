/*
 * YAReader - An open-source ebook reader
 * Copyright (C) 2024-2026 YAReader Contributors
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
import androidx.core.content.edit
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
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.core.SRLog
import kotlin.coroutines.resume

/**
 * The one player for audiobooks. All screens show and control the same one, and it goes on when they are
 * left. The sound itself comes from [AudioPlaybackService]. To be used on the main thread.
 */
object AudioPlayer {
    /** What is in the player. */
    data class Now(
        val book: AudiobookInfo,
        val chapters: List<AudioChapter>,
        val index: Int = 0,
        /** It is playing or about to: what the button shows. */
        val isPlaying: Boolean = false,
        /** It should be playing, but nothing is heard yet. */
        val isWaiting: Boolean = false,
        val isFailed: Boolean = false
    ) {
        val chapter: AudioChapter? get() = chapters.getOrNull(index)
    }

    sealed interface Sleep {
        /** @property at in the time of [SystemClock.elapsedRealtime]. */
        data class At(val at: Long) : Sleep
        data object EndOfChapter : Sleep
    }

    private val log = SRLog.create("audioplayer")
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var controller: MediaController? = null
    private var opening: Job? = null
    private var ticker: Job? = null

    private val _now = MutableStateFlow<Now?>(null)
    val now: StateFlow<Now?> = _now.asStateFlow()

    private val _position = MutableStateFlow(0L)

    /** The place in the chapter in milliseconds. */
    val position: StateFlow<Long> = _position.asStateFlow()

    private val _speed = MutableStateFlow(1f)
    val speed: StateFlow<Float> = _speed.asStateFlow()

    private val _sleep = MutableStateFlow<Sleep?>(null)
    val sleep: StateFlow<Sleep?> = _sleep.asStateFlow()

    /**
     * Puts a book into the player, at the place where it was left. If it is there already, it just goes on.
     *
     * @param chapter begin with this one instead.
     */
    fun open(context: Context, book: AudiobookInfo, chapter: Int? = null, play: Boolean = true) {
        val app = context.applicationContext
        val chapters = book.orderedChapters()
        if (chapters.isEmpty()) return
        opening?.cancel()
        val current = _now.value
        val isShown = current != null && current.book.id == book.id && current.chapters.map { it.uri } == chapters.map { it.uri }
        val place = book.progress?.takeIf { chapter == null }
        val index = (chapter ?: place?.chapterIndex ?: 0).coerceIn(chapters.indices)
        val start = if (place == null || place.chapterIndex != index) 0L else reminded(place)
        if (!isShown) {
            saveProgress(app)
            // Right away: the screens needn't wait for the player to get ready
            _now.value = Now(book, chapters, index, isPlaying = play, isWaiting = play)
            _position.value = start
        }
        opening = scope.launch {
            val player = connect(app)
            if (player == null) {
                _now.update { it?.copy(isPlaying = false, isWaiting = false, isFailed = true) }
                return@launch
            }
            if (isShown && player.mediaItemCount == chapters.size) {
                if (chapter != null) player.seekTo(chapter.coerceIn(chapters.indices), 0L)
                if (player.playbackState == Player.STATE_IDLE) player.prepare()
            } else {
                _speed.value = AudioLibrary.prefs(app).getFloat(SPEED, 1f)
                player.setMediaItems(chapters.mapIndexed { i, it -> mediaItem(book, it, i) }, index, start)
                player.setPlaybackSpeed(_speed.value)
                player.prepare()
            }
            if (play) player.play()
            refresh()
        }
    }

    /** After a while one doesn't know what the last sentence was. */
    private fun reminded(place: AudiobookProgress): Long {
        val isLongAgo = System.currentTimeMillis() - place.updatedAt > 20 * 60_000L
        return (place.positionMs - if (isLongAgo) 10_000L else 0L).coerceAtLeast(0L)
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

    fun toggle() {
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

    private fun isFailed() = _now.value?.isFailed == true

    fun seekTo(positionMs: Long) {
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        refresh()
    }

    /** Moves by [deltaMs], also across the borders of chapters. */
    fun skip(deltaMs: Long) {
        val player = controller ?: return
        val chapters = _now.value?.chapters ?: return
        var index = player.currentMediaItemIndex
        var target = player.currentPosition + deltaMs
        fun length(i: Int) = (if (i == player.currentMediaItemIndex) player.duration.takeIf { it > 0 } else null) ?: chapters[i].durationMs
        while (target < 0 && index > 0 && length(index - 1) > 0) target += length(--index)
        while (index < chapters.lastIndex && length(index) in 1..target) target -= length(index++)
        player.seekTo(index, target.coerceAtLeast(0L))
        refresh()
    }

    fun goToChapter(index: Int, play: Boolean = true) {
        val player = controller ?: return
        if (index !in 0 until player.mediaItemCount) return
        player.seekTo(index, 0L)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        if (play) player.play()
        refresh()
    }

    /** Back to the beginning of the chapter, or to the one before if it has only just begun. */
    fun previousChapter() {
        val index = _now.value?.index ?: return
        goToChapter(if (_position.value > 4000L || index == 0) index else index - 1, play = false)
    }

    fun nextChapter() {
        val index = _now.value?.index ?: return
        goToChapter(index + 1, play = false)
    }

    fun setSpeed(context: Context, speed: Float) {
        _speed.value = speed
        controller?.setPlaybackSpeed(speed)
        AudioLibrary.prefs(context).edit { putFloat(SPEED, speed) }
    }

    fun setSleep(sleep: Sleep?) {
        _sleep.value = sleep
        controller?.volume = 1f
    }

    /** Takes the book out of the player. */
    fun stop(context: Context) {
        opening?.cancel()
        saveProgress(context)
        setSleep(null)
        _now.value = null
        controller?.run {
            stop()
            clearMediaItems()
        }
    }

    private fun saveProgress(context: Context) {
        val now = _now.value ?: return
        val id = now.book.id ?: return
        AudioLibrary.saveProgress(context, AudiobookProgress(id, now.index, controller?.currentPosition ?: _position.value))
    }

    private suspend fun connect(context: Context): MediaController? {
        controller?.takeIf { it.isConnected }?.let { return it }
        controller?.release()
        controller = null
        val service = SessionToken(context, ComponentName(context, AudioPlaybackService::class.java))
        val connecting = MediaController.Builder(context, service).buildAsync()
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
            }, ContextCompat.getMainExecutor(context))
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
                isFailed = player.playerError != null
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
            is Sleep.At -> sleep.at - SystemClock.elapsedRealtime()
            Sleep.EndOfChapter -> if (player.duration > 0) ((player.duration - player.currentPosition) / _speed.value).toLong() else return
        }
        // Quietly, so that nobody wakes up from it. The end of a chapter is still told in full.
        if (_sleep.value is Sleep.At && left < FADE) player.volume = (left / FADE.toFloat()).coerceIn(.05f, 1f)
        if (left > (if (_sleep.value is Sleep.At) 0L else 300L)) return
        player.pause()
        setSleep(null)
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = refresh()

        override fun onPlayerError(error: PlaybackException) {
            log.error("can't play '${_now.value?.chapter?.fileName}'", error)
        }
    }

    private const val SPEED = "speed"
    private const val FADE = 12_000L
}
