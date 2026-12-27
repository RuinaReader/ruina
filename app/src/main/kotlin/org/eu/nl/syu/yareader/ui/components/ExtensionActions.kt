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

package org.eu.nl.syu.yareader.ui.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import org.eu.nl.syu.yareader.extensions.ExtensionAction
import org.eu.nl.syu.yareader.extensions.ExtensionActionInput
import org.eu.nl.syu.yareader.extensions.ExtensionManager
import org.eu.nl.syu.yareader.extensions.ExtensionPlace
import org.eu.nl.syu.yareader.models.BookInfo

/** The button of an action that an extension adds to a screen of the app. */
class ExtensionActionButton(private val extensionId: String, private val action: ExtensionAction, private val place: ExtensionPlace) {
    val title: String get() = action.title.get()

    fun run(context: Context, text: String? = null, book: BookInfo? = null) =
        ExtensionManager.get(context).runAction(extensionId, action.id, ExtensionActionInput(place, text, book))
}

/** The buttons for a place, from all extensions that are turned on. */
@Composable
fun rememberExtensionActions(place: ExtensionPlace): List<ExtensionActionButton> {
    val extensions by ExtensionManager.get(LocalContext.current).extensions.collectAsState()
    return remember(extensions, place) {
        extensions.orEmpty().filter { it.isEnabled }.flatMap { extension ->
            extension.manifest.actionsIn(place).map { ExtensionActionButton(extension.id, it, place) }
        }
    }
}
