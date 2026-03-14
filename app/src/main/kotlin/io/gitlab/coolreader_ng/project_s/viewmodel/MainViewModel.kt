package io.gitlab.coolreader_ng.project_s.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.gitlab.coolreader_ng.project_s.SRProperties
import io.gitlab.coolreader_ng.project_s.SettingsManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application), SettingsManager.OnSettingsChangeListener {

    private val settingsManager = SettingsManager(application, this)
    
    private val _settings = MutableStateFlow(settingsManager.properties)
    val settings: StateFlow<SRProperties> = _settings.asStateFlow()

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
