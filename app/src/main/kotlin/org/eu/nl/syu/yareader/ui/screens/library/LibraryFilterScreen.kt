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

package org.eu.nl.syu.yareader.ui.screens.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.eu.nl.syu.yareader.engine.CREngineNGBinding
import org.eu.nl.syu.yareader.R
import org.eu.nl.syu.yareader.db.DBService
import org.eu.nl.syu.yareader.db.Handbook
import org.eu.nl.syu.yareader.ui.screens.library.GenreSectionCard
import org.eu.nl.syu.yareader.ui.screens.library.buildGenreBrowserSections
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel
import org.eu.nl.syu.yareader.viewmodel.LibraryFilterViewModel.SelectionMode

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryFilterScreen(
    viewModel: LibraryFilterViewModel,
    onDismiss: () -> Unit,
    onAccept: (DBService.BookFilters) -> Unit
) {
    val filters by viewModel.filters.collectAsState()
    val selectionMode by viewModel.selectionMode.collectAsState()
    val isLoading by viewModel.isLoading.collectAsState()
    val referencedGenreIds by viewModel.referencedGenreIds.collectAsState()
    val unsupportedGenreItems by viewModel.unsupportedGenreItems.collectAsState()
    val context = LocalContext.current
    var genreSearch by remember(selectionMode) { mutableStateOf("") }
    val titleRes = when (selectionMode) {
        SelectionMode.Author -> R.string.author
        SelectionMode.Series -> R.string.series
        SelectionMode.Genre -> R.string.genre
        SelectionMode.Keyword -> R.string.keyword
        SelectionMode.Language -> R.string.language
        SelectionMode.Status -> R.string.reading_status
        SelectionMode.Rating -> R.string.rating
        null -> R.string.filters
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        navigationIconContentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    title = { Text(stringResource(titleRes)) },
                    navigationIcon = {
                        IconButton(onClick = {
                            if (selectionMode == null) onDismiss()
                            else viewModel.setSelectionMode(null)
                        }) {
                            Icon(
                                imageVector = if (selectionMode == null) Icons.Default.Close else Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = null
                            )
                        }
                    }
                )
            },
            bottomBar = {
                if (selectionMode == null) {
                    Surface(tonalElevation = 2.dp) {
                        Button(
                            onClick = { filters?.let { onAccept(it) } ?: onDismiss() },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp)
                        ) {
                            Text(stringResource(R.string.show))
                        }
                    }
                }
            }
        ) { padding ->
            Box(modifier = Modifier.padding(padding).fillMaxSize()) {
                if (selectionMode == null) {
                    FilterCategoriesList(
                        filters = filters,
                        onCategoryClick = { viewModel.setSelectionMode(it) },
                        onToggleFilter = { mode, checked -> viewModel.toggleFilter(mode, checked) }
                    )
                } else {
                    val onlyReferenced by viewModel.onlyReferencedGenres.collectAsState()

                    Column {
                        if (selectionMode == SelectionMode.Genre) {
                            OutlinedTextField(
                                value = genreSearch,
                                onValueChange = { genreSearch = it },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                singleLine = true,
                                label = { Text(stringResource(R.string.action_search)) }
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)
                            ) {
                                Checkbox(
                                    checked = onlyReferenced,
                                    onCheckedChange = { viewModel.setOnlyReferencedGenres(it) }
                                )
                                Text(stringResource(R.string.only_involved))
                            }
                            HorizontalDivider()
                        }

                        if (isLoading) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator()
                            }
                        } else {
                            if (selectionMode == SelectionMode.Genre) {
                                val sections = buildGenreBrowserSections(
                                    context = context,
                                    searchQuery = genreSearch,
                                    referencedGenreIds = referencedGenreIds.map { it.toLong() }.toSet(),
                                    onlyReferencedGenres = onlyReferenced,
                                    unsupportedGenres = unsupportedGenreItems
                                )
                                LazyColumn(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    items(sections) { section ->
                                        GenreSectionCard(
                                            section = section,
                                            selectedGenreIds = filters
                                                ?.filter { it.filterField == DBService.BookFilterType.FilterGenreId }
                                                ?.mapNotNull { it.filterValue.toLongOrNull() }
                                                ?.toSet()
                                                .orEmpty(),
                                            onGenreClick = { chip ->
                                                viewModel.selectItem(Handbook.HandbookItem(chip.id, chip.label))
                                            }
                                        )
                                    }
                                }
                            } else {
                                val items by viewModel.handbookItems.collectAsState()
                                LazyColumn {
                                    items(items) { item ->
                                        val displayName = if (selectionMode == SelectionMode.Language) {
                                            CREngineNGBinding.getHumanReadableLocaleName(item.name).ifEmpty { item.name }
                                        } else item.name
                                        val isChecked = isItemSelectedForMode(filters, selectionMode, item)

                                        ListItem(
                                            headlineContent = { Text(displayName) },
                                            leadingContent = {
                                                Checkbox(
                                                    checked = isChecked,
                                                    onCheckedChange = null
                                                )
                                            },
                                            modifier = Modifier.clickable { viewModel.selectItem(item) }
                                        )
                                        HorizontalDivider()
                                    }
                                }
                            }
                        }
                    }

                    // Trigger loading with context for genres if needed.
                    LaunchedEffect(selectionMode) {
                        if (selectionMode == SelectionMode.Genre) {
                            viewModel.loadGenreHandbookWithContext(context)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FilterCategoriesList(
    filters: DBService.BookFilters?,
    onCategoryClick: (SelectionMode) -> Unit,
    onToggleFilter: (SelectionMode, Boolean) -> Unit
) {
    val context = LocalContext.current

    val categories = listOf(
        Triple(SelectionMode.Author, R.string.author, R.string.author_arg),
        Triple(SelectionMode.Series, R.string.series, R.string.series_arg),
        Triple(SelectionMode.Genre, R.string.genre, R.string.genre_arg),
        Triple(SelectionMode.Keyword, R.string.keyword, R.string.keyword_arg),
        Triple(SelectionMode.Language, R.string.language, R.string.language_arg),
        Triple(SelectionMode.Status, R.string.reading_status, R.string.status_arg),
        Triple(SelectionMode.Rating, R.string.rating, R.string.rating_arg)
    )

    LazyColumn {
        items(categories) { (mode, titleRes, valueRes) ->
            val selectedCount = countFiltersForMode(filters, mode)
            val isChecked = selectedCount > 0
            val valueText = if (isChecked) {
                val selectedLabel = context.resources.getQuantityString(
                    R.plurals.filter_selected_count,
                    selectedCount,
                    selectedCount
                )
                stringResource(valueRes, selectedLabel)
            } else {
                stringResource(titleRes)
            }

            ListItem(
                headlineContent = { Text(valueText) },
                supportingContent = { Text(stringResource(R.string.tap_to_customize)) },
                leadingContent = {
                    Checkbox(
                        checked = isChecked,
                        onCheckedChange = { onToggleFilter(mode, it) }
                    )
                },
                modifier = Modifier.clickable { onCategoryClick(mode) }
            )
            HorizontalDivider()
        }
    }
}

private fun countFiltersForMode(filters: DBService.BookFilters?, mode: SelectionMode): Int {
    if (filters == null) return 0
    val types = when (mode) {
        SelectionMode.Author -> listOf(DBService.BookFilterType.FilterAuthor, DBService.BookFilterType.FilterAuthorId)
        SelectionMode.Series -> listOf(DBService.BookFilterType.FilterSeries, DBService.BookFilterType.FilterSeriesId)
        SelectionMode.Genre -> listOf(DBService.BookFilterType.FilterGenreId)
        SelectionMode.Keyword -> listOf(DBService.BookFilterType.FilterKeyword, DBService.BookFilterType.FilterKeywordId)
        SelectionMode.Language -> listOf(DBService.BookFilterType.FilterLanguage)
        SelectionMode.Status -> listOf(DBService.BookFilterType.FilterStatus)
        SelectionMode.Rating -> listOf(DBService.BookFilterType.FilterRating)
    }
    return filters.count { it.filterField in types }
}

private fun isItemSelectedForMode(
    filters: DBService.BookFilters?,
    mode: SelectionMode?,
    item: org.eu.nl.syu.yareader.db.Handbook.HandbookItem
): Boolean {
    if (filters == null || mode == null) return false

    val probe = when (mode) {
        SelectionMode.Author -> DBService.BookFilter(DBService.BookFilterType.FilterAuthorId, item.id.toString())
        SelectionMode.Series -> DBService.BookFilter(DBService.BookFilterType.FilterSeriesId, item.id.toString())
        SelectionMode.Genre -> DBService.BookFilter(DBService.BookFilterType.FilterGenreId, item.id.toString())
        SelectionMode.Keyword -> DBService.BookFilter(DBService.BookFilterType.FilterKeywordId, item.id.toString())
        SelectionMode.Language -> DBService.BookFilter(DBService.BookFilterType.FilterLanguage, item.name)
        SelectionMode.Status -> DBService.BookFilter(DBService.BookFilterType.FilterStatus, item.id.toString())
        SelectionMode.Rating -> DBService.BookFilter(DBService.BookFilterType.FilterRating, item.id.toString())
    }

    return filters.any { it.filterField == probe.filterField && it.filterValue == probe.filterValue }
}
