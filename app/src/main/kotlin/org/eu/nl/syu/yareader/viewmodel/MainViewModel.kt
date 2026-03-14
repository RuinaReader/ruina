package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import org.eu.nl.syu.yareader.SRProperties
import org.eu.nl.syu.yareader.SettingsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application), SettingsManager.OnSettingsChangeListener {

    private val settingsManager = SettingsManager(application, this)
    
    private val _settings = MutableStateFlow(settingsManager.properties)
    val settings: StateFlow<SRProperties> = _settings.asStateFlow()

    private val _showReadingHistory = MutableStateFlow(false)
    val showReadingHistory: StateFlow<Boolean> = _showReadingHistory.asStateFlow()

    private val _selectedBookId = MutableStateFlow<Long?>(null)
    val selectedBookId: StateFlow<Long?> = _selectedBookId.asStateFlow()

    fun showReadingHistory(bookId: Long? = null) {
        _selectedBookId.value = bookId
        _showReadingHistory.value = true
    }

    fun hideReadingHistory() {
        _showReadingHistory.value = false
        _selectedBookId.value = null
    }

    override fun onSettingsChanged(props: SRProperties, oldProps: SRProperties?) {
        viewModelScope.launch {
            _settings.value = SRProperties(props)
        }
    }

    fun updateSetting(key: String, value: String) {
        settingsManager.setSetting(key, value, true)
    }

    fun getSettingsManager() = settingsManager
}
