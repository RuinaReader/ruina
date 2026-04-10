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

package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import android.content.ComponentName
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM
import androidx.media3.common.Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.audio.AudioMediaIdCodec
import org.eu.nl.syu.yareader.audio.AudioChapter
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.audio.AudiobooksRepository
import org.eu.nl.syu.yareader.audio.orderedChapters
import org.eu.nl.syu.yareader.audio.resumeChapterIndex
import org.eu.nl.syu.yareader.audio.resumePositionMs
import org.eu.nl.syu.yareader.playback.AudioPlaybackService

class AudioPlayerViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AudiobooksRepository(application)
    private val log = SRLog.create("audioplayervm")

    private val _connected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = _connected.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _currentAudiobook = MutableStateFlow<AudiobookInfo?>(null)
    val currentAudiobook: StateFlow<AudiobookInfo?> = _currentAudiobook.asStateFlow()

    private val _currentChapterIndex = MutableStateFlow(0)
    val currentChapterIndex: StateFlow<Int> = _currentChapterIndex.asStateFlow()

    private val _positionMs = MutableStateFlow(0L)
    val positionMs: StateFlow<Long> = _positionMs.asStateFlow()

    private val _durationMs = MutableStateFlow(0L)
    val durationMs: StateFlow<Long> = _durationMs.asStateFlow()

    private val _queue = MutableStateFlow<List<AudioChapter>>(emptyList())
    val queue: StateFlow<List<AudioChapter>> = _queue.asStateFlow()

    private val _playbackState = MutableStateFlow(Player.STATE_IDLE)
    val playbackState: StateFlow<Int> = _playbackState.asStateFlow()

    private val _isBuffering = MutableStateFlow(false)
    val isBuffering: StateFlow<Boolean> = _isBuffering.asStateFlow()

    private val _shuffleModeEnabled = MutableStateFlow(false)
    val shuffleModeEnabled: StateFlow<Boolean> = _shuffleModeEnabled.asStateFlow()

    private val _repeatMode = MutableStateFlow(Player.REPEAT_MODE_OFF)
    val repeatMode: StateFlow<Int> = _repeatMode.asStateFlow()

    private val _canSkipPrevious = MutableStateFlow(false)
    val canSkipPrevious: StateFlow<Boolean> = _canSkipPrevious.asStateFlow()

    private val _canSkipNext = MutableStateFlow(false)
    val canSkipNext: StateFlow<Boolean> = _canSkipNext.asStateFlow()

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var pendingAudiobookId: Long? = null
    private var pendingChapterIndex: Int? = null
    private var pendingAutoPlay: Boolean = false

    fun connect() {
        if (controller != null) return
        val token = SessionToken(getApplication(), ComponentName(getApplication(), AudioPlaybackService::class.java))
        val future = MediaController.Builder(getApplication(), token).buildAsync()
        future.addListener({
            runCatching { future.get() }
                .onSuccess { built ->
                    log.info("Connected to MediaController")
                    controller = built
                    controller?.addListener(playerListener)
                    _connected.value = true
                    refreshFromController(built)
                    startProgressTicker()
                    pendingAudiobookId?.let { audiobookId ->
                        loadAudiobook(
                            audiobookId = audiobookId,
                            chapterIndex = pendingChapterIndex,
                            playWhenReady = pendingAutoPlay
                        )
                    }
                }
                .onFailure { log.error("Failed to connect MediaController", it) }
        }, ContextCompat.getMainExecutor(getApplication()))
    }

    fun loadAudiobook(
        audiobookId: Long,
        chapterIndex: Int? = null,
        playWhenReady: Boolean = chapterIndex != null
    ) {
        pendingAudiobookId = audiobookId
        pendingChapterIndex = chapterIndex
        pendingAutoPlay = playWhenReady
        viewModelScope.launch {
            val audiobook = repository.loadById(audiobookId)
            _currentAudiobook.value = audiobook
            val progress = repository.loadProgress(audiobookId)
            val orderedChapters = audiobook?.orderedChapters().orEmpty()
            _queue.value = orderedChapters
            val selectedChapterIndex = chapterIndex?.coerceIn(0, orderedChapters.lastIndex.coerceAtLeast(0))
                ?: progress?.chapterIndex?.coerceIn(0, orderedChapters.lastIndex.coerceAtLeast(0))
                ?: audiobook?.resumeChapterIndex()
                ?: 0
            val startPosition = if (chapterIndex != null) {
                0L
            } else {
                progress?.positionMs?.coerceAtLeast(0L) ?: audiobook?.resumePositionMs() ?: 0L
            }
            _currentChapterIndex.value = selectedChapterIndex
            _positionMs.value = startPosition
            _durationMs.value = orderedChapters.getOrNull(selectedChapterIndex)?.durationMs ?: audiobook?.totalDurationMs ?: 0L
            _playbackState.value = Player.STATE_IDLE
            _isBuffering.value = false
            _errorMessage.value = null

            val items: List<MediaItem> = orderedChapters.mapIndexed { index, chapter ->
                MediaItem.Builder()
                    .setMediaId(AudioMediaIdCodec.encode(audiobookId, index))
                    .setUri(chapter.uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(chapter.title)
                            .setArtist(chapter.artist ?: audiobook?.artist ?: audiobook?.title)
                            .setAlbumTitle(chapter.album ?: audiobook?.album ?: audiobook?.title)
                            .setTrackNumber(chapter.trackNumber ?: (index + 1))
                            .build()
                    )
                    .build()
            }
            // Dump audio file metadata to log for debugging
            try {
                log.info("Loading audiobook id=$audiobookId, chapters=${orderedChapters.size}")
                orderedChapters.forEachIndexed { index, chapter ->
                    log.info(
                        "Chapter[$index]: id=${chapter.id}, fileName='${chapter.fileName}', uri='${chapter.uri}', " +
                                "title='${chapter.title}', artist='${chapter.artist}', album='${chapter.album}', " +
                                "trackNumber=${chapter.trackNumber}, durationMs=${chapter.durationMs}"
                    )
                }
                items.forEachIndexed { index, mi ->
                    val md = mi.mediaMetadata
                    val ch = orderedChapters.getOrNull(index)
                    log.info(
                        "MediaItem[$index]: mediaId='${mi.mediaId}', uri='${ch?.uri}', " +
                                "metadata: title='${md.title?.toString()}', artist='${md.artist?.toString()}', " +
                                "album='${md.albumTitle?.toString()}', trackNumber=${md.trackNumber ?: "null"}"
                    )
                }
            } catch (e: Exception) {
                log.error("Failed to dump audio metadata", e)
            }

            controller?.let { player ->
                if (items.isEmpty()) {
                    player.clearMediaItems()
                    refreshFromController(player)
                } else {
                    player.setMediaItems(items, selectedChapterIndex.coerceIn(0, items.lastIndex), startPosition)
                    player.playWhenReady = playWhenReady
                    player.prepare()
                    if (playWhenReady) {
                        player.play()
                    }
                    refreshFromController(player)
                }
            }
        }
    }

    fun play() { controller?.play() }
    fun pause() { controller?.pause() }
    fun nextChapter() { controller?.seekToNextMediaItem() }
    fun previousChapter() { controller?.seekToPreviousMediaItem() }
    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }
    fun seekBy(deltaMs: Long) {
        val player = controller ?: return
        val current = player.currentPosition.coerceAtLeast(0L)
        val target = (current + deltaMs).coerceAtLeast(0L)
        player.seekTo(target)
    }

    fun toggleShuffle() {
        val player = controller ?: return
        player.shuffleModeEnabled = !player.shuffleModeEnabled
        refreshFromController(player)
    }

    fun toggleRepeatMode() {
        val player = controller ?: return
        player.repeatMode = when (player.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        refreshFromController(player)
    }

    fun seekToChapter(index: Int) {
        val current = controller ?: return
        if (current.mediaItemCount <= 0) return
        current.seekTo(index.coerceIn(0, current.mediaItemCount - 1), 0L)
        refreshFromController(current)
    }

    fun saveProgress() {
        val audiobook = _currentAudiobook.value ?: return
        val audiobookId = audiobook.id ?: return
        viewModelScope.launch {
            val currentController = controller
            val chapterIndex = currentController?.currentMediaItemIndex ?: _currentChapterIndex.value
            val position = currentController?.currentPosition ?: _positionMs.value
            repository.saveProgress(
                AudiobookProgress(
                    audiobookId = audiobookId,
                    chapterIndex = chapterIndex.coerceAtLeast(0),
                    positionMs = position.coerceAtLeast(0L)
                )
            )
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = viewModelScope.launch {
            while (true) {
                delay(500)
                val c = controller ?: continue
                refreshFromController(c)
            }
        }
    }

    private fun refreshFromController(player: Player) {
        _isPlaying.value = player.isPlaying
        _positionMs.value = player.currentPosition.coerceAtLeast(0L)
        _durationMs.value = player.duration.coerceAtLeast(0L)
        _currentChapterIndex.value = player.currentMediaItemIndex.coerceAtLeast(0)
        _playbackState.value = player.playbackState
        _isBuffering.value = player.playbackState == Player.STATE_BUFFERING
        _shuffleModeEnabled.value = player.shuffleModeEnabled
        _repeatMode.value = player.repeatMode
        _canSkipPrevious.value = player.isCommandAvailable(COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM) ||
            player.isCommandAvailable(COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
        _canSkipNext.value = player.isCommandAvailable(COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            _playbackState.value = playbackState
            _isBuffering.value = playbackState == Player.STATE_BUFFERING
            controller?.let(::refreshFromController)
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (!isPlaying) saveProgress()
            controller?.let(::refreshFromController)
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _shuffleModeEnabled.value = shuffleModeEnabled
            controller?.let(::refreshFromController)
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _repeatMode.value = repeatMode
            controller?.let(::refreshFromController)
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            controller?.let(::refreshFromController)
            val chapterDuration = queue.value.getOrNull(_currentChapterIndex.value)?.durationMs
            if (chapterDuration != null && chapterDuration > 0L && _durationMs.value <= 0L) {
                _durationMs.value = chapterDuration
            }
        }

        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) {
            controller?.let(::refreshFromController)
        }

        override fun onPlayerError(error: PlaybackException) {
            _errorMessage.value = error.message ?: error.errorCodeName
            _connected.value = false
            releaseController()
        }
    }

    override fun onCleared() {
        saveProgress()
        progressJob?.cancel()
        releaseController()
        repository.close()
        super.onCleared()
    }

    private fun releaseController() {
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        _connected.value = false
        _isPlaying.value = false
        _isBuffering.value = false
        _canSkipPrevious.value = false
        _canSkipNext.value = false
    }
}
