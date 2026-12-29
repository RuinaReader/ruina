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

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.db.BookFilter
import org.eu.nl.syu.yareader.db.BookFilterType
import org.eu.nl.syu.yareader.db.BookFilters
import org.eu.nl.syu.yareader.db.Handbook
import org.eu.nl.syu.yareader.engine.ReaderEngines
import org.eu.nl.syu.yareader.models.BookInfo
import org.eu.nl.syu.yareader.ui.components.SearchField
import org.eu.nl.syu.yareader.ui.components.book.CHAPTER_MARGIN
import org.eu.nl.syu.yareader.ui.components.book.ChapterScreen
import org.eu.nl.syu.yareader.ui.components.book.ChapterSection
import org.eu.nl.syu.yareader.ui.resources.*
import org.eu.nl.syu.yareader.ui.screens.settings.ClickablePreference
import org.eu.nl.syu.yareader.ui.screens.settings.SwitchPreference
import org.eu.nl.syu.yareader.ui.screens.settings.backup.ChapterActions
import org.eu.nl.syu.yareader.ui.textOf
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel.SelectionMode
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val SelectionMode.title: StringResource
    get() = when (this) {
        SelectionMode.Author -> Res.string.author
        SelectionMode.Series -> Res.string.series
        SelectionMode.Genre -> Res.string.genre
        SelectionMode.Keyword -> Res.string.keyword
        SelectionMode.Language -> Res.string.language
        SelectionMode.Status -> Res.string.reading_status
        SelectionMode.Rating -> Res.string.rating
        SelectionMode.Encryption -> Res.string.filter_encryption
    }

/** Which books are on the shelf. First what to choose by, then the choices. */
@Composable
fun LibraryFilterScreen(
    viewModel: LibraryFilterViewModel,
    onDismiss: () -> Unit,
    onAccept: (BookFilters) -> Unit
) {
    val filters by viewModel.filters.collectAsState()
    val mode by viewModel.selectionMode.collectAsState()
    val shown = mode
    BackHandler(enabled = shown != null) { viewModel.setSelectionMode(null) }
    key(shown) {
        if (shown == null) {
            ChapterScreen(
                title = stringResource(Res.string.filters),
                onBack = onDismiss,
                bar = {
                    ChapterActions(
                        action = stringResource(Res.string.filter_show_books),
                        onAction = { filters?.let(onAccept) ?: onDismiss() },
                        onCancel = null
                    )
                }
            ) {
                item { FilterKinds(filters, onChoose = viewModel::setSelectionMode, onClear = { viewModel.toggleFilter(it, false) }) }
            }
        } else {
            FilterChoices(viewModel, shown, filters)
        }
    }
}

@Composable
private fun FilterKinds(filters: BookFilters?, onChoose: (SelectionMode) -> Unit, onClear: (SelectionMode) -> Unit) {
    Column {
        for (mode in SelectionMode.entries) {
            val count = countFiltersForMode(filters, mode)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    ClickablePreference(
                        title = stringResource(mode.title),
                        summary = if (count > 0) pluralStringResource(Res.plurals.filter_selected_count, count, count) else stringResource(Res.string.filter_all),
                        isHighlighted = count > 0,
                        onClick = { onChoose(mode) }
                    )
                }
                if (count > 0) {
                    TextButton(onClick = { onClear(mode) }, modifier = Modifier.padding(end = 16.dp)) { Text(stringResource(Res.string.clear)) }
                }
            }
        }
    }
}

@Composable
private fun FilterChoices(viewModel: LibraryFilterViewModel, mode: SelectionMode, filters: BookFilters?) {
    val context = LocalContext.current
    val isLoading by viewModel.isLoading.collectAsState()
    val choices by viewModel.handbookItems.collectAsState()
    val onlyReferenced by viewModel.onlyReferencedGenres.collectAsState()
    val referencedGenreIds by viewModel.referencedGenreIds.collectAsState()
    val unsupportedGenres by viewModel.unsupportedGenreItems.collectAsState()
    var search by remember { mutableStateOf("") }
    LaunchedEffect(mode) { if (mode == SelectionMode.Genre) viewModel.loadGenreHandbookWithContext(context) }

    val encrypted = stringResource(Res.string.filter_encrypted)
    val notEncrypted = stringResource(Res.string.filter_not_encrypted)
    val named = remember(choices, mode, context, encrypted, notEncrypted) {
        choices.map { item ->
            val label = when (mode) {
                SelectionMode.Language -> ReaderEngines.active.getHumanReadableLocaleName(item.name).ifEmpty { item.name }
                SelectionMode.Status -> when (item.id.toInt()) {
                    BookInfo.ReadingStatus.NONE.ordinal -> textOf(Res.string.unspecified)
                    BookInfo.ReadingStatus.IN_READING.ordinal -> textOf(Res.string.in_reading)
                    BookInfo.ReadingStatus.DONE.ordinal -> textOf(Res.string.finished_reading)
                    BookInfo.ReadingStatus.PLANNED.ordinal -> textOf(Res.string.planned)
                    else -> item.name
                }
                SelectionMode.Rating -> {
                    val stars = item.id.toInt()
                    if (stars <= 0) textOf(Res.string.unrated)
                    else textOf(Res.plurals.sync_question_rating, stars, stars)
                }
                SelectionMode.Encryption -> if (item.id == 1L) encrypted else notEncrypted
                else -> item.name
            }
            item to label
        }
    }
    val hasSearch = mode == SelectionMode.Genre || named.size > 12 || search.isNotEmpty()
    ChapterScreen(title = stringResource(mode.title), onBack = { viewModel.setSelectionMode(null) }, state = rememberLazyListState()) {
        if (hasSearch) {
            item(key = "search") {
                SearchField(search, stringResource(Res.string.action_search), { search = it }, Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
            }
        }
        if (isLoading) {
            item { LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(horizontal = CHAPTER_MARGIN, vertical = 20.dp)) }
        } else if (mode == SelectionMode.Genre) {
            item(key = "only") {
                SwitchPreference(
                    title = stringResource(Res.string.filter_only_my_genres),
                    checked = onlyReferenced,
                    onCheckedChange = viewModel::setOnlyReferencedGenres
                )
            }
            genreChoices(
                sections = buildGenreBrowserSections(
                    context = context,
                    searchQuery = search,
                    referencedGenreIds = referencedGenreIds.map { it.toLong() }.toSet(),
                    onlyReferencedGenres = onlyReferenced,
                    unsupportedGenres = unsupportedGenres
                ),
                selected = filters?.filter { it.filterField == BookFilterType.FilterGenreId }?.mapNotNull { it.filterValue.toLongOrNull() }?.toSet().orEmpty(),
                onChoose = { viewModel.selectItem(Handbook.HandbookItem(it.id, it.label)) }
            )
        } else {
            items(named.filter { (_, name) -> name.contains(search.trim(), ignoreCase = true) }) { (item, name) ->
                Choice(name, isItemSelectedForMode(filters, mode, item), onChange = { viewModel.selectItem(item) })
            }
        }
    }
}

@Composable
private fun Choice(name: String, isChosen: Boolean, onChange: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(value = isChosen, role = Role.Checkbox, onValueChange = { onChange() })
            .heightIn(min = 54.dp)
            .padding(horizontal = CHAPTER_MARGIN, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = isChosen, onCheckedChange = null)
        Text(
            text = name,
            style = MaterialTheme.typography.bodyLarge,
            color = if (isChosen) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun LazyListScope.genreChoices(sections: List<GenreBrowserSectionUi>, selected: Set<Long>, onChoose: (GenreBrowserChipUi) -> Unit) {
    items(sections) { section ->
        Column {
            ChapterSection(section.title)
            FlowRow(modifier = Modifier.padding(horizontal = CHAPTER_MARGIN), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                section.chips.forEach { chip -> GenreChip(label = chip.label, selected = chip.id in selected, onClick = { onChoose(chip) }) }
            }
        }
    }
}

private fun countFiltersForMode(filters: BookFilters?, mode: SelectionMode): Int {
    if (filters == null) return 0
    val types = when (mode) {
        SelectionMode.Author -> listOf(BookFilterType.FilterAuthor, BookFilterType.FilterAuthorId)
        SelectionMode.Series -> listOf(BookFilterType.FilterSeries, BookFilterType.FilterSeriesId)
        SelectionMode.Genre -> listOf(BookFilterType.FilterGenreId)
        SelectionMode.Keyword -> listOf(BookFilterType.FilterKeyword, BookFilterType.FilterKeywordId)
        SelectionMode.Language -> listOf(BookFilterType.FilterLanguage)
        SelectionMode.Status -> listOf(BookFilterType.FilterStatus)
        SelectionMode.Rating -> listOf(BookFilterType.FilterRating)
        SelectionMode.Encryption -> listOf(BookFilterType.FilterEncrypted)
    }
    return filters.count { it.filterField in types }
}

private fun isItemSelectedForMode(
    filters: BookFilters?,
    mode: SelectionMode?,
    item: org.eu.nl.syu.yareader.db.Handbook.HandbookItem
): Boolean {
    if (filters == null || mode == null) return false

    val probe = when (mode) {
        SelectionMode.Author -> BookFilter(BookFilterType.FilterAuthorId, item.id.toString())
        SelectionMode.Series -> BookFilter(BookFilterType.FilterSeriesId, item.id.toString())
        SelectionMode.Genre -> BookFilter(BookFilterType.FilterGenreId, item.id.toString())
        SelectionMode.Keyword -> BookFilter(BookFilterType.FilterKeywordId, item.id.toString())
        SelectionMode.Language -> BookFilter(BookFilterType.FilterLanguage, item.name)
        SelectionMode.Status -> BookFilter(BookFilterType.FilterStatus, item.id.toString())
        SelectionMode.Rating -> BookFilter(BookFilterType.FilterRating, item.id.toString())
        SelectionMode.Encryption -> BookFilter(BookFilterType.FilterEncrypted, item.id.toString())
    }

    return filters.any { it.filterField == probe.filterField && it.filterValue == probe.filterValue }
}
