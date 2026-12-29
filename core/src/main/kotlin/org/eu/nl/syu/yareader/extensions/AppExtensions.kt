/*
 * Ruina - An open-source ebook reader
 * Copyright (C) 2026 Ruina Contributors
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

package org.eu.nl.syu.yareader.extensions

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** An extension on this device. */
data class InstalledExtension(
    val manifest: ExtensionManifest,
    val isEnabled: Boolean,
    /** The values of its settings, by key. There is one for every setting. */
    val values: Map<String, String>,
    /** The names of the files that the user has chosen, by the key of the setting. Those without a file are missing. */
    val files: Map<String, String> = emptyMap()
) {
    val id: String get() = manifest.id
}

/** What the screens need of the user's extensions. */
interface AppExtensions : BookExtensions {
    /** Null until they are read from the storage. */
    val extensions: StateFlow<List<InstalledExtension>?>

    /** Runs what belongs to a button of an extension. */
    fun runAction(extensionId: String, actionId: String, input: ExtensionActionInput)

    /** Where there are none. */
    object None : AppExtensions, BookExtensions by BookExtensions.None {
        override val extensions = MutableStateFlow(emptyList<InstalledExtension>())
        override fun runAction(extensionId: String, actionId: String, input: ExtensionActionInput) = Unit
    }
}
