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

package org.eu.nl.syu.yareader.ui.screens.settings.extensions

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import java.io.IOException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.eu.nl.syu.yareader.core.SRLog
import org.eu.nl.syu.yareader.extensions.ExtensionFormatException
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.extensions.ExtensionOffer
import org.eu.nl.syu.yareader.extensions.ExtensionTooNewException
import org.eu.nl.syu.yareader.ui.resources.*
import org.jetbrains.compose.resources.StringResource

private val log = SRLog.create("ExtensionInstall")

/** The way from a file to an installed extension. It goes on when the screen is rotated. */
internal class ExtensionInstallViewModel(application: Application) : AndroidViewModel(application) {
    sealed interface Step {
        data object Reading : Step
        data class Asking(val offer: ExtensionOffer, val isInstalling: Boolean = false) : Step

        /** @property detail is for the author of the extension. */
        data class Failed(val title: StringResource, val message: StringResource?, val detail: String? = null) : Step
    }

    private val manager = ExtensionManager.get(application)
    private val _step = MutableStateFlow<Step?>(null)
    val step: StateFlow<Step?> = _step.asStateFlow()
    private var reading: Job? = null

    fun read(uri: Uri) {
        if (_step.value != null) return
        _step.value = Step.Reading
        reading = viewModelScope.launch {
            // A file from the internet can take long, and reading it can't be interrupted: what comes after a cancel is ignored
            _step.value = try {
                Step.Asking(manager.read(uri))
            } catch (e: ExtensionTooNewException) {
                Step.Failed(Res.string.extension_error_invalid_title, Res.string.extension_error_too_new)
            } catch (e: ExtensionFormatException) {
                log.warn("Invalid extension file", e)
                Step.Failed(Res.string.extension_error_invalid_title, Res.string.extension_error_invalid_message, e.message)
            } catch (e: IOException) {
                log.warn("Failed to read extension file", e)
                Step.Failed(Res.string.extension_error_read_title, Res.string.extension_error_read_message, e.message)
            }
        }
    }

    fun install() {
        val asking = _step.value as? Step.Asking ?: return
        if (asking.isInstalling) return
        _step.value = asking.copy(isInstalling = true)
        viewModelScope.launch {
            _step.value = try {
                manager.install(asking.offer)
                null
            } catch (e: IOException) {
                log.warn("Failed to install extension", e)
                Step.Failed(Res.string.extension_error_install_title, Res.string.extension_error_install_message, e.message)
            }
        }
    }

    fun fail(title: StringResource, message: StringResource) {
        _step.value = Step.Failed(title, message)
    }

    /** Closes the dialog that is open. Only an installation that has begun can't be stopped. */
    fun cancel() {
        if ((_step.value as? Step.Asking)?.isInstalling == true) return
        reading?.cancel()
        _step.value = null
    }
}
