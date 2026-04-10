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
import org.eu.nl.syu.yareader.audio.AudiobookInfo
import org.eu.nl.syu.yareader.audio.AudiobooksRepository

class AudiobookDetailsViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = AudiobooksRepository(application)

    private val _audiobook = MutableStateFlow<AudiobookInfo?>(null)
    val audiobook: StateFlow<AudiobookInfo?> = _audiobook.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    private var loadedAudiobookId: Long? = null

    fun loadAudiobook(audiobookId: Long) {
        if (loadedAudiobookId == audiobookId && _audiobook.value?.id == audiobookId) return
        loadedAudiobookId = audiobookId
        viewModelScope.launch {
            _isLoading.value = true
            try {
                _audiobook.value = repository.loadById(audiobookId)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun saveAudiobook(audiobook: AudiobookInfo, onDone: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            val saved = repository.saveAudiobook(audiobook)
            if (saved && audiobook.id != null) {
                _audiobook.value = repository.loadById(audiobook.id)
            }
            onDone?.invoke(saved)
        }
    }

    fun updateChapterOrder(audiobook: AudiobookInfo, orderedChapterUris: List<String>, onDone: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            val audiobookId = audiobook.id ?: return@launch
            val saved = repository.updateChapterOrder(audiobookId, orderedChapterUris)
            if (saved) {
                _audiobook.value = repository.loadById(audiobookId)
            }
            onDone?.invoke(saved)
        }
    }

    fun renameSeries(audiobook: AudiobookInfo, displayName: String, onDone: ((Boolean) -> Unit)? = null) {
        val series = audiobook.series ?: return
        viewModelScope.launch {
            val saved = repository.saveSeries(series.copy(displayName = displayName)) != null
            if (saved && audiobook.id != null) {
                _audiobook.value = repository.loadById(audiobook.id)
            }
            onDone?.invoke(saved)
        }
    }

    override fun onCleared() {
        repository.close()
        super.onCleared()
    }
}
