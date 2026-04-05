/*
 * book reader based on crengine-ng
 * Copyright (C) 2026 by LXReader contributors
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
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

    override fun onCleared() {
        repository.close()
        super.onCleared()
    }
}
