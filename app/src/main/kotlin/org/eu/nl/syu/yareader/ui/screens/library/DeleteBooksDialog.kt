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

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.library.SyncFolder
import org.eu.nl.syu.yareader.library.Trash
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.sync.DeviceSync
import org.eu.nl.syu.yareader.ui.components.Choice
import org.eu.nl.syu.yareader.ui.components.ChoiceBlock

/** Where a book shall be deleted, if the user has more than one device. */
internal enum class DeletionReach {
    OnlyHere,

    /** Syncthing shares the folder, so the file goes from all devices, whatever anybody wants. */
    Everywhere,
    Choice
}

@Composable
internal fun deletionReach(): DeletionReach {
    val state by DeviceSync.state.collectAsState()
    return if (!state.isEnabled || !DeviceSync.hasOthers) DeletionReach.OnlyHere
    else if (state.devices.any { it.isShared }) DeletionReach.Everywhere
    else DeletionReach.Choice
}

/** @param onDelete gets whether the other devices shall do the same. */
@Composable
internal fun DeleteBooksDialog(books: Collection<BookInfo>, onDismiss: () -> Unit, onDelete: (isEverywhere: Boolean) -> Unit) {
    val context = LocalContext.current
    val reach = deletionReach()
    val colors = MaterialTheme.colorScheme
    val title = books.singleOrNull()?.let { it.title?.ifBlank { null } ?: it.fileInfo.fileName }
    val days = remember { Trash.days(context) }
    val hasTrash = remember { SyncFolder.uri(context) != null }
    val text = listOfNotNull(
        if (reach == DeletionReach.Everywhere) stringResource(R.string.delete_books_syncthing) else null,
        if (!hasTrash) null else if (days == 0) stringResource(R.string.delete_books_kept) else pluralStringResource(R.plurals.delete_books_kept_days, days, days)
    ).joinToString(" ")
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(if (title != null) stringResource(R.string.series_delete_title, title) else pluralStringResource(R.plurals.delete_books_title, books.size, books.size))
        },
        text = if (text.isEmpty()) null else ({ Text(text) }),
        confirmButton = {
            if (reach == DeletionReach.Choice) ChoiceBlock(
                Choice(stringResource(R.string.delete_books_everywhere), colors.errorContainer, colors.onErrorContainer) { onDelete(true) },
                Choice(stringResource(R.string.delete_books_here), colors.surfaceContainerHighest, colors.onSurface) { onDelete(false) },
                Choice(stringResource(R.string.cancel), colors.onSurface.copy(alpha = .12f), colors.onSurface, onClick = onDismiss)
            ) else TextButton({ onDelete(reach == DeletionReach.Everywhere) }) { Text(stringResource(R.string.delete), color = colors.error) }
        },
        dismissButton = if (reach == DeletionReach.Choice) null else ({ TextButton(onDismiss) { Text(stringResource(R.string.cancel)) } })
    )
}
