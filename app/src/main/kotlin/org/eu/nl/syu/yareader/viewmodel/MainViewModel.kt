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

package org.eu.nl.syu.yareader.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.eu.nl.syu.yareader.settings.SRProperties
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.settings.SettingsManager
import org.eu.nl.syu.yareader.settings.androidSettings
import org.eu.nl.syu.yareader.ui.components.AppStatusBarCoordinator
import kotlinx.coroutines.launch

class MainViewModel(application: Application) : AndroidViewModel(application), SettingsManager.OnSettingsChangeListener {

    private val settingsManager = androidSettings(application, this)
    init {
        AppStatusBarCoordinator.setIncognito(settingsManager.properties.getBool(PropNames.App.INCOGNITO_MODE, false))
    }

    private val _settings = MutableStateFlow(settingsManager.properties)
    val settings: StateFlow<SRProperties> = _settings.asStateFlow()

    private val _incognitoMode = MutableStateFlow(
        settingsManager.properties.getBool(PropNames.App.INCOGNITO_MODE, false)
    )
    val incognitoMode: StateFlow<Boolean> = _incognitoMode.asStateFlow()

    private val _selectedBookId = MutableStateFlow<Long?>(null)
    val selectedBookId: StateFlow<Long?> = _selectedBookId.asStateFlow()

    fun showReadingHistory(bookId: Long? = null) {
        _selectedBookId.value = bookId
    }

    fun hideReadingHistory() {
        _selectedBookId.value = null
    }

    fun toggleIncognitoMode() {
        setIncognitoMode(!_incognitoMode.value)
    }

    fun setIncognitoMode(enabled: Boolean) {
        settingsManager.setSetting(PropNames.App.INCOGNITO_MODE, enabled, true)
    }

    override fun onSettingsChanged(props: SRProperties, oldProps: SRProperties?) {
        viewModelScope.launch {
            _settings.value = SRProperties(props)
            _incognitoMode.value = props.getBool(PropNames.App.INCOGNITO_MODE, false)
            AppStatusBarCoordinator.setIncognito(_incognitoMode.value)
        }
    }

    fun updateSetting(key: String, value: String) {
        settingsManager.setSetting(key, value, true)
    }

    fun getSettingsManager() = settingsManager
}
