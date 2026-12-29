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

package org.eu.nl.syu.yareader.ui.screens.settings.sync

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.eu.nl.syu.yareader.library.Trash
import org.eu.nl.syu.yareader.settings.PropNames
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.ui.platform.dayAndTime
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.ListPreference
import org.eu.nl.syu.yareader.ui.theme.Literata
import org.eu.nl.syu.yareader.viewmodel.SettingsViewModel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Books that can still be brought back. */
@Composable
internal fun DeletedBooksScreen(viewModel: SettingsViewModel, showIncognitoStrip: Boolean, onBack: () -> Unit) {
    val storage = AppServices.current.storage
    val trash = remember { checkNotNull(storage.trash) }
    val scope = rememberCoroutineScope()
    val entries by trash.entries.collectAsState()
    val properties by viewModel.properties.collectAsState()
    var isEmptying by rememberSaveable { mutableStateOf(false) }
    // Copying a large book back takes a moment, and must not be done twice
    var restoring by remember { mutableStateOf(emptySet<Trash.Entry>()) }
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { trash.load() } }
    BackHandler(onBack = onBack)

    ChapterScreen(stringResource(Res.string.deleted_books), onBack, showIncognitoStrip = showIncognitoStrip) {
        item {
            ListPreference(
                title = stringResource(Res.string.deleted_books_keep),
                currentValue = properties.getProperty(PropNames.App.TRASH_DAYS) ?: Trash.DEFAULT_DAYS.toString(),
                entries = listOf(7, 30, 90, 365).associate { it.toString() to pluralStringResource(Res.plurals.deleted_books_days, it, it) } +
                    ("0" to stringResource(Res.string.deleted_books_forever)),
                onValueChange = { viewModel.setSetting(PropNames.App.TRASH_DAYS, it) }
            )
        }
        val books = entries
        if (books != null && books.isEmpty()) item {
            Text(
                stringResource(Res.string.deleted_books_none), Modifier.padding(horizontal = CHAPTER_MARGIN, vertical = 16.dp),
                style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        items(books.orEmpty(), key = { it.name }) { entry ->
            DeletedBook(entry, isEnabled = entry !in restoring) {
                restoring = restoring + entry
                scope.launch {
                    val isBack = withContext(Dispatchers.IO) { trash.restore(entry, storage) }
                    restoring = restoring - entry
                    if (isBack) viewModel.onBooksArrived()
                    AppServices.current.showMessage(textOf(if (isBack) Res.string.deleted_books_restored else Res.string.deleted_books_failed))
                }
            }
        }
        if (!books.isNullOrEmpty()) item {
            ClickablePreference(title = stringResource(Res.string.deleted_books_empty), summary = stringResource(Res.string.deleted_books_empty_summary), onClick = { isEmptying = true })
        }
    }

    if (isEmptying) AlertDialog(
        onDismissRequest = { isEmptying = false },
        title = { Text(stringResource(Res.string.deleted_books_empty_title)) },
        text = { entries?.size?.let { Text(pluralStringResource(Res.plurals.deleted_books_empty_text, it, it)) } },
        confirmButton = {
            TextButton({
                isEmptying = false
                val all = entries.orEmpty()
                scope.launch(Dispatchers.IO) { trash.delete(all, storage) }
            }) { Text(stringResource(Res.string.delete), color = MaterialTheme.colorScheme.error) }
        },
        dismissButton = { TextButton({ isEmptying = false }) { Text(stringResource(Res.string.cancel)) } }
    )
}

@Composable
private fun DeletedBook(entry: Trash.Entry, isEnabled: Boolean, onRestore: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = CHAPTER_MARGIN, end = CHAPTER_MARGIN - 12.dp, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(entry.title?.ifBlank { null } ?: entry.name, style = MaterialTheme.typography.titleMedium, fontFamily = Literata, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(dayAndTime(entry.at), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        TextButton(onRestore, enabled = isEnabled) { Text(stringResource(Res.string.deleted_books_restore)) }
    }
    HorizontalDivider(Modifier.padding(horizontal = CHAPTER_MARGIN), color = MaterialTheme.colorScheme.outlineVariant)
}
