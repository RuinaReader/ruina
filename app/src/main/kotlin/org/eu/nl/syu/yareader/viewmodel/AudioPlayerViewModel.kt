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
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobookProgress
import org.eu.nl.syu.yareader.audio.AudiobooksRepository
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
                    pendingAudiobookId?.let { loadAudiobook(it) }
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
            progress?.let {
                _currentChapterIndex.value = it.chapterIndex
                _positionMs.value = it.positionMs
            }
            val items: List<MediaItem> = audiobook?.chapters.orEmpty().mapIndexed { index, chapter ->
                MediaItem.Builder()
                    .setMediaId(AudioMediaIdCodec.encode(audiobookId, index))
                    .setUri(chapter.uri)
                    .setMediaMetadata(MediaMetadata.Builder().setTitle(chapter.title).build())
                    .build()
            }
            controller?.let {
                it.setMediaItems(items)
                it.prepare()
            }
        }
    }

    fun play() { controller?.play() }
    fun pause() { controller?.pause() }
    fun nextChapter() { controller?.seekToNextMediaItem() }
    fun previousChapter() { controller?.seekToPreviousMediaItem() }
    fun seekTo(positionMs: Long) { controller?.seekTo(positionMs) }

    fun saveProgress() {
        val audiobook = _currentAudiobook.value ?: return
        val audiobookId = audiobook.id ?: return
        viewModelScope.launch {
            repository.saveProgress(
                AudiobookProgress(
                    audiobookId = audiobookId,
                    chapterIndex = _currentChapterIndex.value,
                    positionMs = _positionMs.value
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
            }
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            if (!isPlaying) saveProgress()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            _currentChapterIndex.value = controller?.currentMediaItemIndex ?: 0
        }
    }

    override fun onCleared() {
        saveProgress()
        progressJob?.cancel()
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
        repository.close()
        super.onCleared()
    }
}
