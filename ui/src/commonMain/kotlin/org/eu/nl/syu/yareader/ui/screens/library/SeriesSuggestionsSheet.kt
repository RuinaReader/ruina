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
@file:OptIn(ExperimentalMaterial3Api::class)

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.AppServices
import org.eu.nl.syu.yareader.image.BookCovers
import org.eu.nl.syu.yareader.library.SeriesSuggestion
import org.eu.nl.syu.yareader.ui.components.book.ShelfBook
import org.eu.nl.syu.yareader.ui.components.book.rememberShelfCover
import org.eu.nl.syu.yareader.ui.platform.PageScrollbar
import org.eu.nl.syu.yareader.ui.platform.hasMouse
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.LibraryViewModel
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/** Leads to the suggestions, above the books. */
@Composable
fun SeriesSuggestionsNotice(suggestions: List<SeriesSuggestion>, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val single = suggestions.singleOrNull()
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer
    ) {
        Column(modifier = Modifier.clickable(role = Role.Button, onClick = onOpen).padding(horizontal = 18.dp, vertical = 14.dp)) {
            Text(
                text = if (single != null) question(single)
                    else pluralStringResource(Res.plurals.series_found, suggestions.size, suggestions.size),
                style = MaterialTheme.typography.titleMedium
            )
            Text(text = stringResource(Res.string.series_found_open), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun question(suggestion: SeriesSuggestion): String {
    val count = suggestion.books.size
    return pluralStringResource(if (suggestion.isNew) Res.plurals.series_found_new else Res.plurals.series_found_more, count, count, suggestion.name)
}

/** Every suggestion with its books, to be accepted or declined. Nothing is changed before that. */
@Composable
fun SeriesSuggestionsSheet(viewModel: LibraryViewModel, bookCoverManager: BookCovers?, onDismiss: () -> Unit) {
    val suggestions by viewModel.seriesSuggestions.collectAsState()
    var isBusy by remember { mutableStateOf(false) }
    val widthPx = with(LocalDensity.current) { LibraryUiDefaults.shelfCoverWidth(isWide = false).roundToPx() }

    LaunchedEffect(suggestions.isEmpty()) { if (suggestions.isEmpty()) onDismiss() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        // A wheel would drag the sheet down
        sheetGesturesEnabled = !hasMouse
    ) {
        Text(
            text = stringResource(Res.string.series_found_title),
            modifier = Modifier.padding(horizontal = 24.dp),
            style = MaterialTheme.typography.titleLarge
        )
        Text(
            text = stringResource(Res.string.series_found_description),
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Box {
            val list = rememberLazyListState()
            LazyColumn(state = list, modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(bottom = 24.dp)) {
                items(suggestions, key = { "${it.name}|${it.books.first().book.id}" }) { suggestion ->
                    Column(modifier = Modifier.fillMaxWidth().padding(top = 20.dp)) {
                        Text(
                            text = question(suggestion),
                            modifier = Modifier.padding(horizontal = 24.dp),
                            style = MaterialTheme.typography.titleMedium
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp)
                        ) {
                            items(suggestion.books, key = { bookItemStableKey(it.book) }) { (book, number) ->
                                ShelfBook(
                                    cover = rememberShelfCover(book, bookCoverManager, widthPx),
                                    behind = emptyList(),
                                    title = book.title?.ifBlank { null } ?: book.fileInfo.fileName ?: stringResource(Res.string.untitled),
                                    subtitle = number?.let { stringResource(Res.string.series_book_number, it) }.orEmpty(),
                                    readFraction = null,
                                    selected = false,
                                    modifier = Modifier.width(96.dp).semantics(mergeDescendants = true) { }
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.align(Alignment.End).padding(horizontal = 24.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            TextButton(onClick = { viewModel.declineSeries(suggestion) }, enabled = !isBusy) {
                                Text(stringResource(Res.string.series_found_decline))
                            }
                            Button(
                                onClick = {
                                    isBusy = true
                                    viewModel.acceptSeries(suggestion) { isDone ->
                                        isBusy = false
                                        if (!isDone) AppServices.current.showMessage(textOf(Res.string.series_change_failed))
                                    }
                                },
                                enabled = !isBusy,
                                shape = MaterialTheme.shapes.small
                            ) {
                                Text(stringResource(if (suggestion.isNew) Res.string.series_found_accept else Res.string.series_found_add))
                            }
                        }
                    }
                }
            }
            PageScrollbar(list)
        }
    }
}
