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
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.audio.AudioSeries
import org.eu.nl.syu.yareader.audio.chapterCount
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobooksRepository

class AudiobooksViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AudiobooksRepository(application)

    private val _audiobooks = MutableStateFlow<List<AudiobookInfo>>(emptyList())
    val audiobooks: StateFlow<List<AudiobookInfo>> = _audiobooks.asStateFlow()

    private val _series = MutableStateFlow<List<AudioSeries>>(emptyList())
    val series: StateFlow<List<AudioSeries>> = _series.asStateFlow()

    private val _selectedAudiobookId = MutableStateFlow<Long?>(null)
    val selectedAudiobookId: StateFlow<Long?> = _selectedAudiobookId.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    init {
        loadCached()
    }

    fun refresh() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                val items = repository.refreshLibrary()
                _audiobooks.value = items
                _series.value = items.mapNotNull { it.series }.distinctBy { it.rootPath }
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun selectAudiobook(audiobookId: Long?) {
        _selectedAudiobookId.value = audiobookId
    }

    private fun loadCached() {
        viewModelScope.launch {
            val items = repository.loadAll()
            _audiobooks.value = items
            _series.value = items.mapNotNull { it.series }.distinctBy { it.rootPath }
        }
    }

    fun ensureAudioRoot() {
        repository.ensureAudioRoot()
    }

    fun renameSeries(audiobook: AudiobookInfo, displayName: String, onDone: (() -> Unit)? = null) {
        val series = audiobook.series ?: return
        viewModelScope.launch {
            repository.saveSeries(series.copy(displayName = displayName))
            refresh()
            onDone?.invoke()
        }
    }

    fun updateChapterOrder(audiobook: AudiobookInfo, orderedChapterUris: List<String>, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            repository.updateChapterOrder(audiobook.id ?: return@launch, orderedChapterUris)
            refresh()
            onDone?.invoke()
        }
    }

    fun audiobookChapterCount(audiobook: AudiobookInfo): Int = audiobook.chapterCount()

    override fun onCleared() {
        repository.close()
        super.onCleared()
    }
}
