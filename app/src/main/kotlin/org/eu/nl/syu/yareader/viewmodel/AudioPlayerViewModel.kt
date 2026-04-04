/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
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
import androidx.media3.common.PlaybackException
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.SRLog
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

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage.asStateFlow()

    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var pendingAudiobookId: Long? = null

    fun connect() {
        if (controller != null) return
        val token = SessionToken(getApplication(), ComponentName(getApplication(), AudioPlaybackService::class.java))
        val future = MediaController.Builder(getApplication(), token).buildAsync()
        future.addListener({
            runCatching { future.get() }
                .onSuccess { built ->
                    controller = built
                    controller?.addListener(playerListener)
                    _connected.value = true
                    startProgressTicker()
                    pendingAudiobookId?.let { audiobookId ->
                        if (_currentAudiobook.value?.id != audiobookId) {
                            loadAudiobook(audiobookId)
                        }
                    }
                }
                .onFailure { log.error("Failed to connect MediaController", it) }
        }, ContextCompat.getMainExecutor(getApplication()))
    }

    fun loadAudiobook(audiobookId: Long) {
        pendingAudiobookId = audiobookId
        viewModelScope.launch {
            val audiobook = repository.loadById(audiobookId)
            _currentAudiobook.value = audiobook
            val progress = repository.loadProgress(audiobookId)
            val orderedChapters = audiobook?.orderedChapters().orEmpty()
            _queue.value = orderedChapters
            val chapterIndex = progress?.chapterIndex?.coerceIn(0, orderedChapters.lastIndex.coerceAtLeast(0)) ?: audiobook?.resumeChapterIndex() ?: 0
            val startPosition = progress?.positionMs?.coerceAtLeast(0L) ?: audiobook?.resumePositionMs() ?: 0L
            _currentChapterIndex.value = chapterIndex
            _positionMs.value = startPosition
            _durationMs.value = orderedChapters.getOrNull(chapterIndex)?.durationMs ?: audiobook?.totalDurationMs ?: 0L
            _playbackState.value = Player.STATE_IDLE
            _isBuffering.value = false

            val items: List<MediaItem> = orderedChapters.mapIndexed { index, chapter ->
                MediaItem.Builder()
                    .setMediaId(AudioMediaIdCodec.encode(audiobookId, index))
                    .setUri(chapter.uri)
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle(chapter.title)
                            .setArtist(chapter.artist ?: audiobook?.artist ?: audiobook?.title)
                            .setAlbumTitle(chapter.album ?: audiobook?.album ?: audiobook?.title)
                            .setTrackNumber(chapter.trackNumber ?: index + 1)
                            .build()
                    )
                    .build()
            }
            controller?.let { player ->
                if (items.isEmpty()) {
                    player.clearMediaItems()
                } else {
                    player.setMediaItems(items, chapterIndex.coerceIn(0, items.lastIndex), startPosition)
                    player.prepare()
                }
            }
        }
    }

    fun play() { controller?.play() }
    fun pause() { controller?.pause() }
    fun nextChapter() { controller?.seekToNextMediaItem() }
    fun previousChapter() { controller?.seekToPreviousMediaItem() }
    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }
    fun seekToChapter(index: Int) {
        val current = controller ?: return
        if (current.mediaItemCount <= 0) return
        current.seekTo(index.coerceIn(0, current.mediaItemCount - 1), 0L)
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
                delay(1000)
                val c = controller ?: continue
                _isPlaying.value = c.isPlaying
                _positionMs.value = c.currentPosition.coerceAtLeast(0L)
                _durationMs.value = c.duration.coerceAtLeast(0L)
                _currentChapterIndex.value = c.currentMediaItemIndex.coerceAtLeast(0)
                _playbackState.value = c.playbackState
                _isBuffering.value = c.playbackState == Player.STATE_BUFFERING
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onPlaybackStateChanged(playbackState: Int) {
            _playbackState.value = playbackState
            _isBuffering.value = playbackState == Player.STATE_BUFFERING
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (!isPlaying) saveProgress()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _currentChapterIndex.value = controller?.currentMediaItemIndex ?: 0
            _positionMs.value = controller?.currentPosition ?: 0L
            _durationMs.value = queue.value.getOrNull(_currentChapterIndex.value)?.durationMs ?: controller?.duration?.coerceAtLeast(0L) ?: 0L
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
    }
}
